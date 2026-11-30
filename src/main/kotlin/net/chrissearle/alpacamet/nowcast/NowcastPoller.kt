package net.chrissearle.alpacamet.nowcast

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.chrissearle.alpacamet.site.Site
import net.chrissearle.alpacamet.site.Sites
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinDuration

private val logger = KotlinLogging.logger {}

/** Polls the Nowcast for every Site, whether or not any N.I.N.A. Install is connected. */
class NowcastPoller(
    private val sites: Sites,
    private val client: NowcastClient,
    private val states: SiteStates,
    private val clock: Clock,
    /** Called after each poll, so the Site is observed even when no N.I.N.A. Install is asking. */
    private val afterPoll: (Site) -> Unit = {}
) {
    /** Starts one poll loop per Site in [scope]; each next poll is scheduled from met.no's Expires header. */
    fun start(scope: CoroutineScope) {
        sites.all.forEach { site ->
            scope.launch {
                while (isActive) {
                    delay(poll(site))
                }
            }
        }
    }

    /** One poll cycle for every Site. The test seam: tests call this directly instead of waiting for the scheduler. */
    suspend fun pollAll() {
        sites.all.forEach { poll(it) }
    }

    /** True once every Site has had at least one poll attempt, whatever its result. */
    fun allAttempted(): Boolean = sites.all.all { states[it.deviceNumber].lastAttemptAt != null }

    /** Polls one Site, records the outcome, and returns how long to wait before polling it again. */
    suspend fun poll(site: Site): Duration {
        val lastModified = states[site.deviceNumber].lastModified
        val result = client.fetch(site, lastModified)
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
                            is NowcastFetch.Fetched -> {
                                updated.copy(
                                    nowcast = fetch.nowcast,
                                    lastModified = fetch.lastModified
                                )
                            }

                            is NowcastFetch.NotModified -> {
                                updated
                            }
                        }
                    }
                )
            }

        afterPoll(site)

        result.onLeft { reason ->
            logger.warn {
                "Nowcast poll failed for Site '${site.name}' (${site.deviceNumber}): $reason"
            }
        }

        return result.fold(
            ifLeft = { backoff(state.consecutiveFailures) },
            ifRight = { fetch -> untilExpiry(fetch.expires, now) }
        )
    }

    private fun untilExpiry(
        expires: Instant?,
        now: Instant
    ): Duration =
        expires
            ?.let {
                java.time.Duration
                    .between(now, it)
                    .toKotlinDuration()
            }?.coerceIn(MIN_INTERVAL, MAX_INTERVAL)
            ?: MAX_INTERVAL

    private fun backoff(failures: Int): Duration =
        (FIRST_RETRY * (1 shl (failures - 1).coerceIn(0, MAX_BACKOFF_DOUBLINGS))).coerceAtMost(MAX_INTERVAL)

    companion object {
        val MIN_INTERVAL = 1.minutes
        val MAX_INTERVAL = 5.minutes
        val FIRST_RETRY = 30.seconds
        private const val MAX_BACKOFF_DOUBLINGS = 4
    }
}
