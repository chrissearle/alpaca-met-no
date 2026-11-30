package net.chrissearle.alpacamet.safety

import net.chrissearle.alpacamet.config.SafetySettings
import net.chrissearle.alpacamet.nowcast.Nowcast
import net.chrissearle.alpacamet.nowcast.SiteState
import net.chrissearle.alpacamet.nowcast.SiteStates
import net.chrissearle.alpacamet.site.Site
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** Why a Site is Unsafe. */
enum class UnsafeCause {
    NoNowcast,
    StaleNowcast,
    RadarCoverage,
    Rain,
    DryPeriod
}

/** The Safe-or-Unsafe answer currently held for a Site, shared by every N.I.N.A. Install connected to it. */
sealed interface Verdict {
    val reason: String

    data class Safe(
        override val reason: String
    ) : Verdict

    data class Unsafe(
        val cause: UnsafeCause,
        override val reason: String
    ) : Verdict
}

fun Verdict.isSafe() = this is Verdict.Safe

fun interface Verdicts {
    fun verdictFor(site: Site): Verdict
}

private val STEP_LENGTH: Duration = Duration.ofMinutes(5)

/** A step with a measured precipitation rate above the threshold. */
private data class Rain(
    val time: Instant,
    val rate: Double
)

/**
 * The Verdict for a Site from what is known about it. Pure: everything it depends on is passed in. In order:
 *
 * 1. Fail Closed - no Nowcast, a Nowcast older than the staleness limit, or Radar Coverage temporarily unavailable
 *    is Unsafe. A failed poll does not by itself make a Site Unsafe: the last good Nowcast stands until it is stale,
 *    so one bad poll doesn't open and close the roof.
 *    A Site with no Radar Coverage at all is Safe: it is outside the radar area for good, so Unsafe would mean
 *    never imaging there. The reason says the Nowcast cannot see rain at the Site.
 * 2. Rain - any step from the one covering [now] up to now + Look-ahead Window with rain above the threshold is Unsafe.
 * 3. Dry Period - once rain has been seen in the window, Unsafe until a whole Dry Period has passed since it was last
 *    seen. With no memory of rain (e.g. just started) there is nothing to wait out.
 */
fun evaluate(
    settings: SafetySettings,
    state: SiteState,
    now: Instant
): Verdict {
    val nowcast = state.nowcast
    val lastSuccessAt = state.lastSuccessAt
    val staleAfter = Duration.ofMinutes(settings.staleAfterMinutes.toLong())

    return when {
        nowcast == null || lastSuccessAt == null -> {
            Verdict.Unsafe(
                UnsafeCause.NoNowcast,
                state.lastFailure?.let { "No Nowcast received yet: $it" } ?: "No Nowcast received yet"
            )
        }

        Duration.between(lastSuccessAt, now) > staleAfter -> {
            Verdict.Unsafe(
                UnsafeCause.StaleNowcast,
                "Nowcast is stale: last successful poll at $lastSuccessAt" +
                    state.lastFailure?.let { " ($it)" }.orEmpty()
            )
        }

        nowcast.radarCoverage.isNoCoverage -> {
            Verdict.Safe(
                "No Radar Coverage at this Site: the Nowcast cannot see rain here, so rain never makes it Unsafe"
            )
        }

        !nowcast.radarCoverage.isOk -> {
            Verdict.Unsafe(UnsafeCause.RadarCoverage, "Radar Coverage is '${nowcast.radarCoverage.value}'")
        }

        else -> {
            rainVerdict(settings, nowcast, state.rainLastSeenAt, now)
        }
    }
}

private fun rainVerdict(
    settings: SafetySettings,
    nowcast: Nowcast,
    rainLastSeenAt: Instant?,
    now: Instant
): Verdict {
    val windowEnd = now.plus(Duration.ofMinutes(settings.lookAheadMinutes.toLong()))
    val rain =
        nowcast.steps
            .filter { step -> step.time.plus(STEP_LENGTH) > now && step.time <= windowEnd }
            .firstNotNullOfOrNull { step ->
                step.precipitationRate?.takeIf { it > settings.rainThresholdMmPerHour }?.let { Rain(step.time, it) }
            }
    val dryFrom = rainLastSeenAt?.plus(Duration.ofMinutes(settings.dryPeriodMinutes.toLong()))

    return when {
        rain != null -> {
            Verdict.Unsafe(
                UnsafeCause.Rain,
                "Rain of ${rain.rate} mm/h expected at ${rain.time}, within the Look-ahead Window"
            )
        }

        dryFrom != null && now < dryFrom -> {
            Verdict.Unsafe(
                UnsafeCause.DryPeriod,
                "Waiting out the Dry Period: rain last seen at $rainLastSeenAt; Safe from $dryFrom if it stays dry"
            )
        }

        else -> {
            Verdict.Safe(
                "No rain above ${settings.rainThresholdMmPerHour} mm/h in the next ${settings.lookAheadMinutes} minutes"
            )
        }
    }
}

/**
 * Verdicts from the polled Nowcast held for each Site. Every evaluation is also an observation: when it finds rain in
 * the Look-ahead Window, the Site's rain-last-seen time moves to now, which is what the Dry Period counts from.
 */
class NowcastVerdicts(
    private val states: SiteStates,
    private val clock: Clock
) : Verdicts {
    override fun verdictFor(site: Site): Verdict {
        val now = Instant.now(clock)
        val verdict = evaluate(site.safety, states[site.deviceNumber], now)

        if (verdict is Verdict.Unsafe && verdict.cause == UnsafeCause.Rain) {
            states.update(site.deviceNumber) { state ->
                state.copy(rainLastSeenAt = maxOf(state.rainLastSeenAt ?: now, now))
            }
        }

        return verdict
    }
}
