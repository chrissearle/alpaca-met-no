package net.chrissearle.alpacamet.forecast

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.chrissearle.alpacamet.metno.MetNoFetch
import net.chrissearle.alpacamet.metno.PollSchedule
import net.chrissearle.alpacamet.site.Site
import net.chrissearle.alpacamet.site.Sites
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val logger = KotlinLogging.logger {}

/** Polls every Site's Locationforecast in the background, independently of the Nowcast. */
class LocationforecastPoller(
    private val sites: Sites,
    private val client: LocationforecastClient,
    private val states: ForecastStates,
    private val clock: Clock
) {
    fun start(scope: CoroutineScope) {
        sites.all.forEach { site ->
            scope.launch {
                while (isActive) {
                    delay(poll(site))
                }
            }
        }
    }

    suspend fun pollAll() {
        sites.all.forEach { poll(it) }
    }

    /** Polls one Site, records the outcome, and returns how long to wait before polling it again. */
    suspend fun poll(site: Site): Duration {
        val result = client.fetch(site, states[site.deviceNumber].lastModified)
        val now = Instant.now(clock)

        val state =
            states.update(site.deviceNumber) { current ->
                result.fold(
                    ifLeft = { reason ->
                        current.copy(
                            lastAttemptAt = now,
                            lastFailure = reason,
                            consecutiveFailures =
                                current.consecutiveFailures + 1
                        )
                    },
                    ifRight = { fetch ->
                        val updated =
                            current.copy(
                                lastAttemptAt = now,
                                lastSuccessAt = now,
                                lastFailure = null,
                                consecutiveFailures = 0
                            )
                        when (fetch) {
                            is MetNoFetch.Fetched -> {
                                updated.copy(
                                    forecast = fetch.value,
                                    lastModified = fetch.lastModified
                                )
                            }

                            is MetNoFetch.NotModified -> {
                                updated
                            }
                        }
                    }
                )
            }

        result.onLeft { reason ->
            logger.warn { "Location Forecast poll failed for Site '${site.name}' (${site.deviceNumber}): $reason" }
        }

        return result.fold(
            ifLeft = { SCHEDULE.afterFailure(state.consecutiveFailures) },
            ifRight = { fetch -> SCHEDULE.afterSuccess(fetch.expires, now) }
        )
    }

    private companion object {
        private const val MAX_BACKOFF_DOUBLINGS = 6

        /** The model updates about hourly: poll between 10 and 60 minutes, retrying from 1 minute. */
        val SCHEDULE = PollSchedule(10.minutes, 60.minutes, 1.minutes, MAX_BACKOFF_DOUBLINGS)
    }
}
