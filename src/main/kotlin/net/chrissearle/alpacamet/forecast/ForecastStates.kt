package net.chrissearle.alpacamet.forecast

import net.chrissearle.alpacamet.site.DeviceNumber
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** What the Alpaca Server knows about one Site's Locationforecast. Kept in memory only. */
data class ForecastState(
    val forecast: Locationforecast? = null,
    val lastAttemptAt: Instant? = null,
    val lastSuccessAt: Instant? = null,
    val lastModified: String? = null,
    val lastFailure: String? = null,
    val consecutiveFailures: Int = 0
)

class ForecastStates {
    private val states = ConcurrentHashMap<DeviceNumber, ForecastState>()

    operator fun get(deviceNumber: DeviceNumber): ForecastState = states[deviceNumber] ?: ForecastState()

    fun update(
        deviceNumber: DeviceNumber,
        change: (ForecastState) -> ForecastState
    ): ForecastState {
        var updated = ForecastState()
        states.compute(deviceNumber) { _, current -> change(current ?: ForecastState()).also { updated = it } }
        return updated
    }
}
