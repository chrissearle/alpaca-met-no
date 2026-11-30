package net.chrissearle.alpacamet.alpaca

import arrow.core.getOrElse
import arrow.core.raise.either
import io.ktor.server.application.Application
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.chrissearle.alpacamet.api.BuildInfo

fun Application.configureManagementRouting(
    devices: Devices,
    transactions: ServerTransactions
) {
    routing {
        get("/management/apiversions") {
            val parameters = AlpacaParameters(call.request.queryParameters, caseSensitive = false)
            respondJson(
                envelope(parameters.clientTransactionId, transactions.next(), JsonArray(listOf(JsonPrimitive(1))))
            )
        }

        get("/management/v1/description") {
            val parameters = AlpacaParameters(call.request.queryParameters, caseSensitive = false)
            val version = either { BuildInfo.imageTag() }.getOrElse { "unknown" }
            val description =
                buildJsonObject {
                    put("ServerName", "alpaca-met-no")
                    put("Manufacturer", "alpaca-met-no (github.com/chrissearle/alpaca-met-no)")
                    put("ManufacturerVersion", version)
                    put("Location", "Nordic area")
                }
            respondJson(envelope(parameters.clientTransactionId, transactions.next(), description))
        }

        get("/management/v1/configureddevices") {
            val parameters = AlpacaParameters(call.request.queryParameters, caseSensitive = false)
            val configured =
                buildJsonArray {
                    devices.all.forEach { device ->
                        add(
                            buildJsonObject {
                                put("DeviceName", device.name)
                                put("DeviceType", device.type.displayName)
                                put("DeviceNumber", device.site.deviceNumber.value)
                                put("UniqueID", device.type.uniqueId(device.site.deviceNumber))
                            }
                        )
                    }
                }
            respondJson(envelope(parameters.clientTransactionId, transactions.next(), configured))
        }
    }
}
