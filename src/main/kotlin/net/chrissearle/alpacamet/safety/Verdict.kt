package net.chrissearle.alpacamet.safety

import net.chrissearle.alpacamet.site.Site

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

/** Fail Closed: until Nowcast polling exists, no Site has a trustworthy Nowcast, so every Site is Unsafe. */
object NoNowcastVerdicts : Verdicts {
    override fun verdictFor(site: Site): Verdict = Verdict.Unsafe("No Nowcast received yet")
}
