package net.chrissearle.alpacamet.discovery

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.BoundDatagramSocket
import io.ktor.network.sockets.Datagram
import io.ktor.network.sockets.InetSocketAddress
import io.ktor.network.sockets.aSocket
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString

private val logger = KotlinLogging.logger {}

/** The probe an Alpaca client broadcasts; the trailing digit is the discovery protocol version. */
private const val DISCOVERY_PROBE = "alpacadiscovery"

/**
 * Alpaca UDP discovery: answers each `alpacadiscovery1` broadcast with the HTTP port of the Alpaca API,
 * so N.I.N.A. can find the server on a LAN by itself. The client learns our address from the reply.
 */
class AlpacaDiscovery(
    private val discoveryPort: Int,
    private val alpacaPort: Int,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val reply = """{"AlpacaPort":$alpacaPort}"""

    fun start(scope: CoroutineScope) {
        scope.launch(dispatcher) {
            SelectorManager(dispatcher).use { selector ->
                aSocket(selector)
                    .udp()
                    .bind(InetSocketAddress("0.0.0.0", discoveryPort)) { reuseAddress = true }
                    .use { socket ->
                        logger.info { "Alpaca discovery listening on UDP $discoveryPort (AlpacaPort $alpacaPort)" }
                        answer(socket)
                    }
            }
        }
    }

    private suspend fun CoroutineScope.answer(socket: BoundDatagramSocket) {
        while (isActive) {
            val datagram = socket.receive()
            val probe = datagram.packet.readString().trim()

            if (probe.startsWith(DISCOVERY_PROBE)) {
                socket.send(Datagram(Buffer().apply { writeString(reply) }, datagram.address))
            }
        }
    }
}
