package net.chrissearle.alpacamet.alpaca

import net.chrissearle.alpacamet.site.DeviceNumber
import java.util.concurrent.ConcurrentHashMap

/**
 * Which N.I.N.A. Installs are connected to which device. Tracked per ClientID, because several
 * installs can share one Site and one disconnecting must never disconnect the others.
 */
class Connections {
    private data class Key(
        val type: DeviceType,
        val deviceNumber: DeviceNumber,
        val clientId: Long
    )

    private val connected = ConcurrentHashMap.newKeySet<Key>()

    fun isConnected(
        type: DeviceType,
        deviceNumber: DeviceNumber,
        clientId: Long
    ) = Key(type, deviceNumber, clientId) in connected

    fun set(
        type: DeviceType,
        deviceNumber: DeviceNumber,
        clientId: Long,
        connect: Boolean
    ) {
        val key = Key(type, deviceNumber, clientId)
        if (connect) connected.add(key) else connected.remove(key)
    }
}
