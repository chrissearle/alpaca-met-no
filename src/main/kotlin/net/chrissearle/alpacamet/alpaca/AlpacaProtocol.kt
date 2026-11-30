package net.chrissearle.alpacamet.alpaca

import io.ktor.http.Parameters
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicLong

private const val UINT32_MASK = 0xFFFF_FFFFL

private const val NOT_IMPLEMENTED = 0x400
private const val INVALID_VALUE = 0x401
private const val NOT_CONNECTED = 0x407
private const val INVALID_OPERATION = 0x40B
private const val ACTION_NOT_IMPLEMENTED = 0x40C

/** Alpaca/ASCOM error numbers, returned in the body of an HTTP 200 response. */
enum class AlpacaErrorNumber(
    val value: Int
) {
    NotImplemented(NOT_IMPLEMENTED),
    InvalidValue(INVALID_VALUE),
    NotConnected(NOT_CONNECTED),
    InvalidOperation(INVALID_OPERATION),
    ActionNotImplemented(ACTION_NOT_IMPLEMENTED)
}

/** Why a device member could not answer. */
sealed interface AlpacaFailure {
    /** A device-level error: HTTP 200 with ErrorNumber/ErrorMessage in the envelope. */
    data class DeviceError(
        val number: AlpacaErrorNumber,
        val message: String
    ) : AlpacaFailure

    /** A protocol-level error (unknown device, member or malformed parameter): HTTP 400 with a plain-text message. */
    data class BadRequest(
        val message: String
    ) : AlpacaFailure
}

fun notImplemented(member: String) =
    AlpacaFailure.DeviceError(AlpacaErrorNumber.NotImplemented, "$member is not implemented")

/**
 * Parameters of one Alpaca request. GET parameter names are matched case-insensitively;
 * PUT form parameter names are matched exactly, as the Alpaca specification requires.
 */
class AlpacaParameters(
    private val parameters: Parameters,
    private val caseSensitive: Boolean
) {
    // Ktor's Parameters ignore case on lookup, so matching is done on the names explicitly.
    operator fun get(name: String): String? =
        parameters
            .names()
            .firstOrNull { it.equals(name, ignoreCase = !caseSensitive) }
            ?.let { parameters.getAll(it)?.firstOrNull() }

    /** ClientID and ClientTransactionID are uint32; anything missing or invalid is treated as 0. */
    fun uint32(name: String): Long = this[name]?.trim()?.toLongOrNull()?.takeIf { it in 0..UINT32_MASK } ?: 0L

    val clientId: Long get() = uint32("ClientID")

    val clientTransactionId: Long get() = uint32("ClientTransactionID")
}

class ServerTransactions {
    private val counter = AtomicLong(0)

    fun next(): Long = counter.incrementAndGet() and UINT32_MASK
}

/** The standard Alpaca response envelope. [value] is omitted for members that return nothing. */
fun envelope(
    clientTransactionId: Long,
    serverTransactionId: Long,
    value: JsonElement? = null,
    error: AlpacaFailure.DeviceError? = null
): JsonObject =
    buildJsonObject {
        value?.let { put("Value", it) }
        put("ClientTransactionID", clientTransactionId)
        put("ServerTransactionID", serverTransactionId)
        put("ErrorNumber", error?.number?.value ?: 0)
        put("ErrorMessage", error?.message.orEmpty())
    }

fun Boolean.json() = JsonPrimitive(this)

fun String.json() = JsonPrimitive(this)

fun Int.json() = JsonPrimitive(this)
