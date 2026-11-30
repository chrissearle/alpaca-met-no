package net.chrissearle.alpacamet.metno

import java.time.Instant
import kotlin.time.Duration
import kotlin.time.toKotlinDuration

/** How long to wait before polling a MET Norway product again. */
class PollSchedule(
    private val minInterval: Duration,
    private val maxInterval: Duration,
    private val firstRetry: Duration,
    private val maxBackoffDoublings: Int
) {
    /** After a success: until met.no's Expires, kept within the min and max interval (max when there is none). */
    fun afterSuccess(
        expires: Instant?,
        now: Instant
    ): Duration =
        expires
            ?.let {
                java.time.Duration
                    .between(now, it)
                    .toKotlinDuration()
            }?.coerceIn(minInterval, maxInterval)
            ?: maxInterval

    /** After [failures] failures in a row: back off from the first retry, doubling, never beyond the max interval. */
    fun afterFailure(failures: Int): Duration =
        (firstRetry * (1 shl (failures - 1).coerceIn(0, maxBackoffDoublings))).coerceAtMost(maxInterval)
}
