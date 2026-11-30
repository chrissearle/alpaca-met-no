package net.chrissearle.alpacamet.metno

import arrow.core.Either
import arrow.core.raise.either
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import net.chrissearle.alpacamet.site.Site
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private const val COORDINATE_DECIMALS = 4

/** What one request to api.met.no produced. */
sealed interface MetNoFetch<out T> {
    val expires: Instant?

    data class Fetched<T>(
        val value: T,
        val lastModified: String?,
        override val expires: Instant?
    ) : MetNoFetch<T>

    /** HTTP 304: what we already hold is still current. */
    data class NotModified(
        override val expires: Instant?
    ) : MetNoFetch<Nothing>
}

/**
 * A conditional GET of one MET Norway product for a Site, following met.no's terms: the configured User-Agent is
 * set on [this] client, coordinates are rounded to 4 decimals, and If-Modified-Since is sent when we hold a
 * Last-Modified. Every failure - network, HTTP status or [parse] - comes back as a reason, never an exception.
 */
suspend fun <T> HttpClient.fetchMetNo(
    url: String,
    site: Site,
    lastModified: String?,
    parse: (String) -> Either<String, T>
): Either<String, MetNoFetch<T>> =
    either {
        // Either.catch rethrows CancellationException, so stopping a poller still works.
        val response =
            Either
                .catch {
                    get(url) {
                        parameter("lat", site.latitude.toCoordinate())
                        parameter("lon", site.longitude.toCoordinate())
                        lastModified?.let { header(HttpHeaders.IfModifiedSince, it) }
                    }
                }.mapLeft { "request to met.no failed: ${it::class.simpleName}: ${it.message}" }
                .bind()

        when (response.status) {
            HttpStatusCode.NotModified -> {
                MetNoFetch.NotModified(response.expires())
            }

            HttpStatusCode.OK -> {
                MetNoFetch.Fetched(
                    value = parse(response.bodyAsText()).bind(),
                    lastModified = response.headers[HttpHeaders.LastModified],
                    expires = response.expires()
                )
            }

            else -> {
                raise("met.no answered HTTP ${response.status.value}")
            }
        }
    }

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
