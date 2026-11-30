package net.chrissearle.alpacamet.safety

import net.chrissearle.alpacamet.config.SafetySettings
import net.chrissearle.alpacamet.nowcast.Nowcast
import net.chrissearle.alpacamet.nowcast.SiteState
import net.chrissearle.alpacamet.nowcast.SiteStates
import net.chrissearle.alpacamet.site.Site
import java.time.Clock
import java.time.Duration
import java.time.Instant

/** The Safe-or-Unsafe answer currently held for a Site, shared by every N.I.N.A. Install connected to it. */
sealed interface Verdict {
    val reason: String

    data class Safe(
        override val reason: String
    ) : Verdict

    data class Unsafe(
        override val reason: String
    ) : Verdict
}

fun Verdict.isSafe() = this is Verdict.Safe

fun interface Verdicts {
    fun verdictFor(site: Site): Verdict
}

private val STEP_LENGTH: Duration = Duration.ofMinutes(5)

/**
 * The Verdict for a Site from what is known about it. Pure: everything it depends on is passed in.
 *
 * Fail Closed comes first - no Nowcast, Radar Coverage not ok, or a Nowcast older than the staleness limit is Unsafe.
 * Otherwise any step from the one covering [now] up to now + Look-ahead Window with rain above the threshold is Unsafe.
 * A failed poll does not by itself make a Site Unsafe: the last good Nowcast stands until it is stale, so one bad poll
 * doesn't open and close the roof.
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
            Verdict.Unsafe(state.lastFailure?.let { "No Nowcast received yet: $it" } ?: "No Nowcast received yet")
        }

        Duration.between(lastSuccessAt, now) > staleAfter -> {
            Verdict.Unsafe(
                "Nowcast is stale: last successful poll at $lastSuccessAt" +
                    state.lastFailure?.let { " ($it)" }.orEmpty()
            )
        }

        !nowcast.radarCoverage.isOk -> {
            Verdict.Unsafe("Radar Coverage is '${nowcast.radarCoverage.value}'")
        }

        else -> {
            rainVerdict(settings, nowcast, now)
        }
    }
}

private fun rainVerdict(
    settings: SafetySettings,
    nowcast: Nowcast,
    now: Instant
): Verdict {
    val windowEnd = now.plus(Duration.ofMinutes(settings.lookAheadMinutes.toLong()))
    val rain =
        nowcast.steps.firstOrNull { step ->
            step.time.plus(STEP_LENGTH) > now &&
                step.time <= windowEnd &&
                step.precipitationRate > settings.rainThresholdMmPerHour
        }

    return if (rain != null) {
        Verdict.Unsafe("Rain of ${rain.precipitationRate} mm/h expected at ${rain.time}, within the Look-ahead Window")
    } else {
        Verdict.Safe(
            "No rain above ${settings.rainThresholdMmPerHour} mm/h in the next ${settings.lookAheadMinutes} minutes"
        )
    }
}

/** Verdicts from the polled Nowcast held for each Site. */
class NowcastVerdicts(
    private val states: SiteStates,
    private val clock: Clock
) : Verdicts {
    override fun verdictFor(site: Site): Verdict = evaluate(site.safety, states[site.deviceNumber], Instant.now(clock))
}
