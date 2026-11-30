package net.chrissearle.alpacamet.forecast

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.ktor.client.HttpClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.chrissearle.alpacamet.metno.MetNoFetch
import net.chrissearle.alpacamet.metno.fetchMetNo
import net.chrissearle.alpacamet.site.Site
import java.time.Duration
import java.time.Instant

private const val LOCATIONFORECAST_PATH = "/weatherapi/locationforecast/2.0/compact"
private val HOUR: Duration = Duration.ofHours(1)

/** One hourly Locationforecast step; only what the Nowcast doesn't provide is kept. */
data class ForecastStep(
    val time: Instant,
    val cloudAreaFraction: Double?
)

/**
 * MET Norway's hourly weather-model forecast for a Site. Used only for values the Nowcast doesn't provide -
 * today just cloud cover - and never for the Verdict.
 */
data class Locationforecast(
    val updatedAt: Instant,
    val steps: List<ForecastStep>
) {
    /** The hourly step covering [now] (time <= now < time + 1 hour), if the forecast has one. */
    fun stepAt(now: Instant): ForecastStep? = steps.firstOrNull { it.time <= now && now < it.time.plus(HOUR) }
}

class LocationforecastClient(
    private val httpClient: HttpClient,
    private val baseUrl: String
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(
        site: Site,
        lastModified: String?
    ): Either<String, MetNoFetch<Locationforecast>> =
        httpClient.fetchMetNo(baseUrl.trimEnd('/') + LOCATIONFORECAST_PATH, site, lastModified, ::parse)

    private fun parse(body: String): Either<String, Locationforecast> =
        either {
            val forecast =
                Either
                    .catch { json.decodeFromString(LocationforecastDocument.serializer(), body).toLocationforecast() }
                    .mapLeft { "Locationforecast could not be parsed: ${it.message?.lineSequence()?.firstOrNull()}" }
                    .bind()
            ensure(forecast.steps.isNotEmpty()) { "Locationforecast had no steps" }
            forecast
        }
}

private fun LocationforecastDocument.toLocationforecast() =
    Locationforecast(
        updatedAt = Instant.parse(properties.meta.updatedAt),
        steps =
            properties.timeseries
                .map { ForecastStep(Instant.parse(it.time), it.data.instant.details.cloudAreaFraction) }
                .sortedBy { it.time }
    )

@Serializable
private data class LocationforecastDocument(
    val properties: Properties
) {
    @Serializable
    data class Properties(
        val meta: Meta,
        val timeseries: List<Entry>
    )

    @Serializable
    data class Meta(
        @SerialName("updated_at") val updatedAt: String
    )

    @Serializable
    data class Entry(
        val time: String,
        val data: Data
    )

    @Serializable
    data class Data(
        val instant: Instant
    )

    @Serializable
    data class Instant(
        val details: Details
    )

    @Serializable
    data class Details(
        @SerialName("cloud_area_fraction") val cloudAreaFraction: Double? = null
    )
}
