package net.chrissearle.alpacamet.alpaca

import arrow.core.right
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.chrissearle.alpacamet.safety.Verdicts
import net.chrissearle.alpacamet.safety.isSafe
import net.chrissearle.alpacamet.site.Site
import java.time.Clock
import java.time.Instant

class SafetyMonitorDevice(
    site: Site,
    connections: Connections,
    private val verdicts: Verdicts,
    private val clock: Clock
) : AlpacaDevice(DeviceType.SafetyMonitor, site, connections) {
    override val description: String
        get() = "Rain safety for ${site.name} from the MET Norway radar Nowcast. $CREDIT."

    /** IsSafe is false for a client that isn't connected, as the Alpaca specification requires. */
    private fun isSafe(parameters: AlpacaParameters) = connected(parameters) && verdicts.verdictFor(site).isSafe()

    override fun typeGet(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult? =
        when (member) {
            "issafe" -> {
                isSafe(parameters).json().right()
            }

            "devicestate" -> {
                requireConnected(parameters, member) {
                    JsonArray(
                        listOf(
                            state("IsSafe") { put("Value", isSafe(parameters)) },
                            state("TimeStamp") { put("Value", Instant.now(clock).toString()) }
                        )
                    ).right()
                }
            }

            else -> {
                null
            }
        }

    private fun state(
        name: String,
        value: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit
    ) = buildJsonObject {
        put("Name", name)
        value()
    }
}
