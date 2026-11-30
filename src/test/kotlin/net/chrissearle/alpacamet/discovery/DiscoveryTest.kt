package net.chrissearle.alpacamet.discovery

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.chrissearle.alpacamet.appTest
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

private const val REPLY_WAIT_MILLIS = 200
private const val ATTEMPTS = 20

private fun freeUdpPort(): Int = DatagramSocket(0).use { it.localPort }

/** Sends [probe] to the discovery port a few times, returning the first reply, or null if none comes. */
private suspend fun discover(
    port: Int,
    probe: String = "alpacadiscovery1",
    attempts: Int = ATTEMPTS,
    dispatcher: CoroutineDispatcher = Dispatchers.IO
): String? =
    withContext(dispatcher) {
        DatagramSocket().use { socket ->
            socket.soTimeout = REPLY_WAIT_MILLIS
            val bytes = probe.toByteArray()
            repeat(attempts) {
                socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getLoopbackAddress(), port))
                try {
                    val buffer = ByteArray(256)
                    val reply = DatagramPacket(buffer, buffer.size)
                    socket.receive(reply)
                    return@withContext String(reply.data, 0, reply.length)
                } catch (_: SocketTimeoutException) {
                    // listener may still be binding - try again
                }
            }
            null
        }
    }

class DiscoveryTest :
    FunSpec({
        test("answers an Alpaca discovery probe with the HTTP port of the Alpaca API") {
            val port = freeUdpPort()
            appTest(
                overrides =
                    mapOf(
                        "alpaca.discovery.enabled" to "true",
                        "alpaca.discovery.port" to "$port",
                        "ktor.deployment.port" to "12345"
                    )
            ) {
                startApplication()

                discover(port) shouldBe """{"AlpacaPort":12345}"""
            }
        }

        test("ignores datagrams that aren't discovery probes") {
            val port = freeUdpPort()
            appTest(overrides = mapOf("alpaca.discovery.enabled" to "true", "alpaca.discovery.port" to "$port")) {
                startApplication()
                discover(port) shouldBe """{"AlpacaPort":11111}""" // listener is up

                discover(port, probe = "hello", attempts = 3) shouldBe null
            }
        }

        test("when turned off, nothing listens on the discovery port") {
            val port = freeUdpPort()
            appTest(overrides = mapOf("alpaca.discovery.enabled" to "false", "alpaca.discovery.port" to "$port")) {
                startApplication()

                discover(port, attempts = 3) shouldBe null
                DatagramSocket(port).use { it.localPort shouldBe port } // the port is free to bind
            }
        }
    })
