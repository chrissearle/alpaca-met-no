package net.chrissearle.alpacamet.site

import net.chrissearle.alpacamet.config.SafetySettings

/** The integer in every Alpaca request that says which Site is being asked about. Home is 0. */
@JvmInline
value class DeviceNumber(
    val value: Int
) {
    override fun toString() = value.toString()
}

/** A named, fixed place where a rig may be set up, identified by its Device Number. */
data class Site(
    val deviceNumber: DeviceNumber,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val safety: SafetySettings
)

class Sites(
    sites: List<Site>
) {
    private val byNumber = sites.associateBy { it.deviceNumber }

    val all: List<Site> = sites.sortedBy { it.deviceNumber.value }

    operator fun get(deviceNumber: DeviceNumber): Site? = byNumber[deviceNumber]
}
