package net.chrissearle.alpacamet.alpaca

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import net.chrissearle.alpacamet.site.Site

const val DRIVER_VERSION = "0.1"
const val CREDIT = "Weather data from MET Norway (api.met.no), CC BY 4.0"
const val NOT_AFFILIATED = "Not affiliated with MET Norway, ASCOM or N.I.N.A."

typealias MemberResult = Either<AlpacaFailure, JsonElement?>

/**
 * One Alpaca device for one Site. The members every ASCOM device shares live here;
 * a device type adds its own through [typeGet].
 */
abstract class AlpacaDevice(
    val type: DeviceType,
    val site: Site,
    private val connections: Connections
) {
    val name: String get() = "alpaca-met-no ${site.name}"

    abstract val description: String

    protected fun connected(parameters: AlpacaParameters) =
        connections.isConnected(type, site.deviceNumber, parameters.clientId)

    protected fun requireConnected(
        parameters: AlpacaParameters,
        member: String,
        block: () -> MemberResult
    ): MemberResult =
        if (connected(parameters)) {
            block()
        } else {
            AlpacaFailure
                .DeviceError(
                    AlpacaErrorNumber.NotConnected,
                    "$member requires the device to be connected"
                ).left()
        }

    /** Members specific to the device type; null when the member is unknown for this type. */
    protected abstract fun typeGet(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult?

    /** PUT members specific to the device type; null when the member is unknown for this type. */
    protected open fun typePut(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult? = null

    fun get(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult =
        when (member) {
            "connected" -> {
                connected(parameters).json().right()
            }

            "connecting" -> {
                false.json().right()
            }

            "description" -> {
                description.json().right()
            }

            "driverinfo" -> {
                "alpaca-met-no: rain safety from the MET Norway Nowcast. $CREDIT. $NOT_AFFILIATED"
                    .json()
                    .right()
            }

            "driverversion" -> {
                DRIVER_VERSION.json().right()
            }

            "interfaceversion" -> {
                type.interfaceVersion.json().right()
            }

            "name" -> {
                name.json().right()
            }

            "supportedactions" -> {
                JsonArray(emptyList()).right()
            }

            else -> {
                typeGet(member, parameters) ?: unknownMember(member)
            }
        }

    fun put(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult =
        when (member) {
            "connected" -> {
                setConnected(parameters)
            }

            "connect" -> {
                connect(parameters, connect = true)
            }

            "disconnect" -> {
                connect(parameters, connect = false)
            }

            "action" -> {
                AlpacaFailure
                    .DeviceError(
                        AlpacaErrorNumber.ActionNotImplemented,
                        "No actions are supported"
                    ).left()
            }

            "commandblind", "commandbool", "commandstring" -> {
                notImplemented(member).left()
            }

            else -> {
                typePut(member, parameters) ?: unknownMember(member)
            }
        }

    private fun setConnected(parameters: AlpacaParameters): MemberResult =
        when (parameters["Connected"]?.trim()?.lowercase()) {
            "true" -> connect(parameters, connect = true)
            "false" -> connect(parameters, connect = false)
            else -> AlpacaFailure.BadRequest("Connected must be True or False").left()
        }

    private fun connect(
        parameters: AlpacaParameters,
        connect: Boolean
    ): MemberResult {
        connections.set(type, site.deviceNumber, parameters.clientId, connect)
        return null.right()
    }

    private fun unknownMember(member: String): MemberResult =
        AlpacaFailure.BadRequest("Unknown member '$member' for ${type.displayName}").left()
}
