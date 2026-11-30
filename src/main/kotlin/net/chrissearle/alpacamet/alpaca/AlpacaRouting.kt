package net.chrissearle.alpacamet.alpaca

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import net.chrissearle.alpacamet.site.DeviceNumber

private val alpacaJson = Json { explicitNulls = false }

fun Application.configureAlpacaRouting(
    devices: Devices,
    transactions: ServerTransactions
) {
    routing {
        route("/api/v1/{deviceType}/{deviceNumber}/{member}") {
            get {
                val parameters = AlpacaParameters(call.request.queryParameters, caseSensitive = false)
                respondMember(devices, transactions, parameters) { device, member -> device.get(member, parameters) }
            }
            put {
                val parameters = AlpacaParameters(call.receiveParameters(), caseSensitive = true)
                respondMember(devices, transactions, parameters) { device, member -> device.put(member, parameters) }
            }
        }
    }
}

private suspend fun RoutingContext.respondMember(
    devices: Devices,
    transactions: ServerTransactions,
    parameters: AlpacaParameters,
    invoke: (AlpacaDevice, String) -> Either<AlpacaFailure, JsonElement?>
) {
    val result =
        findDevice(devices).flatMap { device ->
            invoke(device, call.parameters["member"].orEmpty())
        }

    result
        .onLeft { failure ->
            when (failure) {
                is AlpacaFailure.BadRequest -> {
                    call.respondText(failure.message, ContentType.Text.Plain, HttpStatusCode.BadRequest)
                }

                is AlpacaFailure.DeviceError -> {
                    respondJson(envelope(parameters.clientTransactionId, transactions.next(), error = failure))
                }
            }
        }.onRight { value ->
            respondJson(envelope(parameters.clientTransactionId, transactions.next(), value = value))
        }
}

private fun RoutingContext.findDevice(devices: Devices): Either<AlpacaFailure, AlpacaDevice> =
    either {
        val typeName = call.parameters["deviceType"].orEmpty()
        val numberText = call.parameters["deviceNumber"].orEmpty()

        val type =
            ensureNotNull(DeviceType.fromUrl(typeName)) { AlpacaFailure.BadRequest("Unknown device type '$typeName'") }
        val number =
            ensureNotNull(numberText.toIntOrNull()?.let(::DeviceNumber)) {
                AlpacaFailure.BadRequest("Device number '$numberText' is not a number")
            }

        ensureNotNull(devices[type, number]) {
            AlpacaFailure.BadRequest("No ${type.displayName} with device number $number: no Site is configured for it")
        }
    }

suspend fun RoutingContext.respondJson(body: JsonObject) =
    call.respondText(alpacaJson.encodeToString(JsonObject.serializer(), body), ContentType.Application.Json)
