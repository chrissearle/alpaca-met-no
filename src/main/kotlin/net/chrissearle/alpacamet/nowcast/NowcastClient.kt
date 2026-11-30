package net.chrissearle.alpacamet.nowcast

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
import java.time.Instant

private const val NOWCAST_PATH = "/weatherapi/nowcast/2.0/complete"

/** Fetches MET Norway's Nowcast for a Site (see [fetchMetNo] for how met.no's terms are followed). */
class NowcastClient(
    private val httpClient: HttpClient,
    private val baseUrl: String
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(
        site: Site,
        lastModified: String?
    ): Either<String, MetNoFetch<Nowcast>> =
        httpClient.fetchMetNo(baseUrl.trimEnd('/') + NOWCAST_PATH, site, lastModified, ::parse)

    private fun parse(body: String): Either<String, Nowcast> =
        either {
            val nowcast =
                Either
                    .catch { json.decodeFromString(NowcastDocument.serializer(), body).toNowcast() }
                    .mapLeft { "met.no response could not be parsed: ${it.message?.lineSequence()?.firstOrNull()}" }
                    .bind()
            ensure(nowcast.steps.isNotEmpty()) { "met.no response had no Nowcast steps" }
            nowcast
        }
}

private fun NowcastDocument.toNowcast(): Nowcast =
    Nowcast(
        updatedAt = Instant.parse(properties.meta.updatedAt),
        radarCoverage = RadarCoverage(properties.meta.radarCoverage),
        steps =
            properties.timeseries
                .map { entry ->
                    val details = entry.data.instant.details
                    NowcastStep(
                        time = Instant.parse(entry.time),
                        precipitationRate = details.precipitationRate,
                        airTemperature = details.airTemperature,
                        relativeHumidity = details.relativeHumidity,
                        windSpeed = details.windSpeed,
                        windSpeedOfGust = details.windSpeedOfGust,
                        windFromDirection = details.windFromDirection
                    )
                }.sortedBy { it.time }
    )

@Serializable
private data class NowcastDocument(
    val properties: Properties
) {
    @Serializable
    data class Properties(
        val meta: Meta,
        val timeseries: List<Entry>
    )

    @Serializable
    data class Meta(
        @SerialName("updated_at") val updatedAt: String,
        @SerialName("radar_coverage") val radarCoverage: String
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
        @SerialName("precipitation_rate") val precipitationRate: Double? = null,
        @SerialName("air_temperature") val airTemperature: Double? = null,
        @SerialName("relative_humidity") val relativeHumidity: Double? = null,
        @SerialName("wind_speed") val windSpeed: Double? = null,
        @SerialName("wind_speed_of_gust") val windSpeedOfGust: Double? = null,
        @SerialName("wind_from_direction") val windFromDirection: Double? = null
    )
}
