package net.chrissearle.alpacamet.nowcast

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.chrissearle.alpacamet.site.Site
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private const val NOWCAST_PATH = "/weatherapi/nowcast/2.0/complete"
private const val COORDINATE_DECIMALS = 4

/** What one Nowcast request produced. */
sealed interface NowcastFetch {
    val expires: Instant?

    data class Fetched(
        val nowcast: Nowcast,
        val lastModified: String?,
        override val expires: Instant?
    ) : NowcastFetch

    /** HTTP 304: the Nowcast we already hold is still current. */
    data class NotModified(
        override val expires: Instant?
    ) : NowcastFetch
}

/**
 * Fetches MET Norway's Nowcast for a Site. Follows met.no's terms: the configured User-Agent is set on the
 * HTTP client, coordinates are rounded to 4 decimals, and If-Modified-Since is sent when we hold a Last-Modified.
 */
class NowcastClient(
    private val httpClient: HttpClient,
    private val baseUrl: String
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(
        site: Site,
        lastModified: String?
    ): Either<String, NowcastFetch> =
        either {
            // Either.catch rethrows CancellationException, so stopping the poller still works.
            val response =
                Either
                    .catch {
                        httpClient.get(baseUrl.trimEnd('/') + NOWCAST_PATH) {
                            parameter("lat", site.latitude.toCoordinate())
                            parameter("lon", site.longitude.toCoordinate())
                            lastModified?.let { header(HttpHeaders.IfModifiedSince, it) }
                        }
                    }.mapLeft { "request to met.no failed: ${it::class.simpleName}: ${it.message}" }
                    .bind()

            when (response.status) {
                HttpStatusCode.NotModified -> {
                    NowcastFetch.NotModified(response.expires())
                }

                HttpStatusCode.OK -> {
                    NowcastFetch.Fetched(
                        nowcast = parse(response.bodyAsText()).bind(),
                        lastModified = response.headers[HttpHeaders.LastModified],
                        expires = response.expires()
                    )
                }

                else -> {
                    raise("met.no answered HTTP ${response.status.value}")
                }
            }
        }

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

/** Rounds to the 4 decimals MET Norway's terms allow, without trailing zeros. */
internal fun Double.toCoordinate(): String =
    BigDecimal
        .valueOf(this)
        .setScale(COORDINATE_DECIMALS, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()

private fun HttpResponse.expires(): Instant? =
    headers[HttpHeaders.Expires]?.let {
        runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull()
    }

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
        @SerialName("precipitation_rate") val precipitationRate: Double,
        @SerialName("air_temperature") val airTemperature: Double? = null,
        @SerialName("relative_humidity") val relativeHumidity: Double? = null,
        @SerialName("wind_speed") val windSpeed: Double? = null,
        @SerialName("wind_speed_of_gust") val windSpeedOfGust: Double? = null,
        @SerialName("wind_from_direction") val windFromDirection: Double? = null
    )
}
