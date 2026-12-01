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

/**
 * One hourly Locationforecast step. [precipitationAmount] is the amount forecast for the hour starting at [time]
 * (mm, so also the mean rate in mm/h); MET Norway omits it far into the forecast, where steps are 6-hourly.
 */
data class ForecastStep(
    val time: Instant,
    val cloudAreaFraction: Double? = null,
    val airTemperature: Double? = null,
    val relativeHumidity: Double? = null,
    val windSpeed: Double? = null,
    val windFromDirection: Double? = null,
    val precipitationAmount: Double? = null
)

/**
 * MET Norway's hourly weather-model forecast for a Site. ObservingConditions uses it for cloud cover, and for any
 * other value the Nowcast can't give right now. Never used for the Verdict.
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
                    .mapLeft { "Location Forecast could not be parsed: ${it.message?.lineSequence()?.firstOrNull()}" }
                    .bind()
            ensure(forecast.steps.isNotEmpty()) { "Location Forecast had no steps" }
            forecast
        }
}

private fun LocationforecastDocument.toLocationforecast() =
    Locationforecast(
        updatedAt = Instant.parse(properties.meta.updatedAt),
        steps =
            properties.timeseries
                .map { entry ->
                    val details = entry.data.instant.details
                    ForecastStep(
                        time = Instant.parse(entry.time),
                        cloudAreaFraction = details.cloudAreaFraction,
                        airTemperature = details.airTemperature,
                        relativeHumidity = details.relativeHumidity,
                        windSpeed = details.windSpeed,
                        windFromDirection = details.windFromDirection,
                        precipitationAmount =
                            entry.data.next1Hours
                                ?.details
                                ?.precipitationAmount
                    )
                }.sortedBy { it.time }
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
        val instant: Instant,
        @SerialName("next_1_hours") val next1Hours: Period? = null
    )

    @Serializable
    data class Period(
        val details: PeriodDetails? = null
    )

    @Serializable
    data class PeriodDetails(
        @SerialName("precipitation_amount") val precipitationAmount: Double? = null
    )

    @Serializable
    data class Instant(
        val details: Details
    )

    @Serializable
    data class Details(
        @SerialName("cloud_area_fraction") val cloudAreaFraction: Double? = null,
        @SerialName("air_temperature") val airTemperature: Double? = null,
        @SerialName("relative_humidity") val relativeHumidity: Double? = null,
        @SerialName("wind_speed") val windSpeed: Double? = null,
        @SerialName("wind_from_direction") val windFromDirection: Double? = null
    )
}
