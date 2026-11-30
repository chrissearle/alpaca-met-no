package net.chrissearle.alpacamet.alpaca

import net.chrissearle.alpacamet.site.DeviceNumber
import java.util.UUID

enum class DeviceType(
    /** The name as used in management responses, e.g. "SafetyMonitor". */
    val displayName: String,
    val interfaceVersion: Int
) {
    SafetyMonitor("SafetyMonitor", interfaceVersion = 3),
    ObservingConditions("ObservingConditions", interfaceVersion = 2);

    /** The lower-case name used in device URLs, e.g. "safetymonitor". */
    val urlName: String = displayName.lowercase()

    /** Stable across restarts and hosts, so N.I.N.A. keeps recognising the device. */
    fun uniqueId(deviceNumber: DeviceNumber): String =
        UUID.nameUUIDFromBytes("alpaca-met-no/$displayName/$deviceNumber".toByteArray()).toString()

    companion object {
        /** Alpaca URLs are lower case; any other casing is not a device type (HTTP 400). */
        fun fromUrl(name: String): DeviceType? = entries.firstOrNull { it.urlName == name }
    }
}
