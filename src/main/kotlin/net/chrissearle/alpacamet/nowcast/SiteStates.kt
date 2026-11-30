package net.chrissearle.alpacamet.nowcast

import net.chrissearle.alpacamet.site.DeviceNumber
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** What the Alpaca Server knows about one Site's weather. Kept in memory only. */
data class SiteState(
    val nowcast: Nowcast? = null,
    val lastAttemptAt: Instant? = null,
    /** When met.no last answered successfully: a new Nowcast (200) or confirmation ours is current (304). */
    val lastSuccessAt: Instant? = null,
    val lastModified: String? = null,
    val lastFailure: String? = null,
    val consecutiveFailures: Int = 0,
    /** The last time rain was seen within the Look-ahead Window; the Dry Period counts from here. */
    val rainLastSeenAt: Instant? = null
)

class SiteStates {
    private val states = ConcurrentHashMap<DeviceNumber, SiteState>()

    operator fun get(deviceNumber: DeviceNumber): SiteState = states[deviceNumber] ?: SiteState()

    fun update(
        deviceNumber: DeviceNumber,
        change: (SiteState) -> SiteState
    ): SiteState {
        var updated = SiteState()
        states.compute(deviceNumber) { _, current -> change(current ?: SiteState()).also { updated = it } }
        return updated
    }
}
