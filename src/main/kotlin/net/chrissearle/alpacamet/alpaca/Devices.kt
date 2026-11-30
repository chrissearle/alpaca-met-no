package net.chrissearle.alpacamet.alpaca

import net.chrissearle.alpacamet.forecast.ForecastStates
import net.chrissearle.alpacamet.nowcast.SiteStates
import net.chrissearle.alpacamet.safety.Verdicts
import net.chrissearle.alpacamet.site.DeviceNumber
import net.chrissearle.alpacamet.site.Sites
import java.time.Clock

/** Every Alpaca device the server offers: one of each device type per Site, under the Site's Device Number. */
class Devices(
    sites: Sites,
    verdicts: Verdicts,
    states: SiteStates,
    forecasts: ForecastStates,
    clock: Clock,
    connections: Connections = Connections()
) {
    val all: List<AlpacaDevice> =
        sites.all.flatMap { site ->
            listOf(
                SafetyMonitorDevice(site, connections, verdicts, clock),
                ObservingConditionsDevice(site, connections, states, forecasts, clock)
            )
        }

    private val byKey = all.associateBy { it.type to it.site.deviceNumber }

    operator fun get(
        type: DeviceType,
        deviceNumber: DeviceNumber
    ): AlpacaDevice? = byKey[type to deviceNumber]
}
