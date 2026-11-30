package net.chrissearle.alpacamet.alpaca

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import net.chrissearle.alpacamet.alpacaGet
import net.chrissearle.alpacamet.alpacaPut
import net.chrissearle.alpacamet.appTest
import net.chrissearle.alpacamet.json

private const val HOME = "/api/v1/safetymonitor/0"
private const val NOT_CONNECTED = 0x407

class SafetyMonitorTest :
    FunSpec({
        test("IsSafe is false for a client that has not connected") {
            appTest {
                val body = client.alpacaGet("$HOME/issafe", "ClientID" to 1).json()

                body["Value"]!!.jsonPrimitive.boolean shouldBe false
                body["ErrorNumber"]!!.jsonPrimitive.int shouldBe 0
            }
        }

        test("IsSafe is false (Fail Closed) for a connected client while there is no Nowcast") {
            appTest {
                client.alpacaPut("$HOME/connected", "Connected" to "True", "ClientID" to 1).status shouldBe
                    HttpStatusCode.OK

                client
                    .alpacaGet("$HOME/connected", "ClientID" to 1)
                    .json()["Value"]!!
                    .jsonPrimitive.boolean shouldBe
                    true
                client
                    .alpacaGet("$HOME/issafe", "ClientID" to 1)
                    .json()["Value"]!!
                    .jsonPrimitive.boolean shouldBe false
            }
        }

        test("one client disconnecting does not disconnect another client on the same Site") {
            appTest {
                client.alpacaPut("$HOME/connect", "ClientID" to 1)
                client.alpacaPut("$HOME/connect", "ClientID" to 2)
                client.alpacaPut("$HOME/disconnect", "ClientID" to 2)

                client
                    .alpacaGet("$HOME/connected", "ClientID" to 1)
                    .json()["Value"]!!
                    .jsonPrimitive.boolean shouldBe
                    true
                client
                    .alpacaGet("$HOME/connected", "ClientID" to 2)
                    .json()["Value"]!!
                    .jsonPrimitive.boolean shouldBe
                    false
                client
                    .alpacaGet("$HOME/connecting", "ClientID" to 1)
                    .json()["Value"]!!
                    .jsonPrimitive.boolean shouldBe
                    false
            }
        }

        test("DeviceState needs a connection and then reports IsSafe and a TimeStamp") {
            appTest {
                client
                    .alpacaGet(
                        "$HOME/devicestate",
                        "ClientID" to 1
                    ).json()["ErrorNumber"]!!
                    .jsonPrimitive.int shouldBe
                    NOT_CONNECTED

                client.alpacaPut("$HOME/connect", "ClientID" to 1)
                val state = client.alpacaGet("$HOME/devicestate", "ClientID" to 1).json()["Value"]!!.jsonArray

                state.map { it.jsonObject["Name"]!!.jsonPrimitive.content } shouldContainExactly
                    listOf("IsSafe", "TimeStamp")
                state[0].jsonObject["Value"]!!.jsonPrimitive.boolean shouldBe false
            }
        }

        test("ClientTransactionID is echoed, ServerTransactionID increments, GET parameter names ignore case") {
            appTest {
                val first = client.alpacaGet("$HOME/name", "clienttransactionid" to 41).json()
                val second = client.alpacaGet("$HOME/name", "CLIENTTRANSACTIONID" to 42).json()

                first["ClientTransactionID"]!!.jsonPrimitive.long shouldBe 41
                second["ClientTransactionID"]!!.jsonPrimitive.long shouldBe 42
                second["ServerTransactionID"]!!.jsonPrimitive.long shouldBe
                    first["ServerTransactionID"]!!.jsonPrimitive.long + 1
            }
        }

        test("a missing or invalid ClientTransactionID is returned as 0") {
            appTest {
                client
                    .alpacaGet("$HOME/name")
                    .json()["ClientTransactionID"]!!
                    .jsonPrimitive.long shouldBe 0
                client
                    .alpacaGet(
                        "$HOME/name",
                        "ClientTransactionID" to "abc"
                    ).json()["ClientTransactionID"]!!
                    .jsonPrimitive.long shouldBe
                    0
            }
        }

        test("common members describe the device and credit MET Norway") {
            appTest {
                client
                    .alpacaGet("$HOME/interfaceversion")
                    .json()["Value"]!!
                    .jsonPrimitive.int shouldBe 3
                client
                    .alpacaGet("$HOME/name")
                    .json()["Value"]!!
                    .jsonPrimitive.content shouldContain "Home"
                client
                    .alpacaGet("$HOME/description")
                    .json()["Value"]!!
                    .jsonPrimitive.content shouldContain "MET Norway"
                client
                    .alpacaGet("$HOME/driverinfo")
                    .json()["Value"]!!
                    .jsonPrimitive.content shouldContain "CC BY 4.0"
                client
                    .alpacaGet("$HOME/supportedactions")
                    .json()["Value"]!!
                    .jsonArray.size shouldBe 0
            }
        }

        test("Action and Command members are not implemented") {
            appTest {
                client
                    .alpacaPut(
                        "$HOME/action",
                        "Action" to "x",
                        "Parameters" to ""
                    ).json()["ErrorNumber"]!!
                    .jsonPrimitive.int shouldBe
                    0x40C
                client
                    .alpacaPut(
                        "$HOME/commandblind",
                        "Command" to "x",
                        "Raw" to "False"
                    ).json()["ErrorNumber"]!!
                    .jsonPrimitive.int shouldBe
                    0x400
            }
        }

        context("protocol errors are HTTP 400") {
            test("a Device Number with no Site") {
                appTest {
                    val response = client.alpacaGet("/api/v1/safetymonitor/1/issafe")
                    response.status shouldBe HttpStatusCode.BadRequest
                    response.bodyAsText() shouldContain "no Site"
                }
            }
            test("an unknown device type") {
                appTest { client.alpacaGet("/api/v1/telescope/0/name").status shouldBe HttpStatusCode.BadRequest }
            }
            test("a non-numeric Device Number") {
                appTest {
                    client
                        .alpacaGet(
                            "/api/v1/safetymonitor/home/name"
                        ).status shouldBe HttpStatusCode.BadRequest
                }
            }
            test("an unknown member") {
                appTest { client.alpacaGet("$HOME/nosuchmember").status shouldBe HttpStatusCode.BadRequest }
            }
            test("a device type or member that is not lower case") {
                appTest {
                    client.alpacaGet("/api/v1/SAFETYMONITOR/0/name").status shouldBe HttpStatusCode.BadRequest
                    client.alpacaGet("$HOME/Name").status shouldBe HttpStatusCode.BadRequest
                }
            }
            test("PUT parameter names in the wrong case") {
                appTest {
                    client.alpacaPut("$HOME/connected", "connected" to "True").status shouldBe HttpStatusCode.BadRequest
                    client
                        .alpacaPut(
                            "$HOME/connect",
                            "clienttransactionid" to 9
                        ).json()["ClientTransactionID"]!!
                        .jsonPrimitive.long shouldBe
                        0
                }
            }
            test("an invalid Connected value") {
                appTest {
                    client.alpacaPut("$HOME/connected", "Connected" to "maybe").status shouldBe
                        HttpStatusCode.BadRequest
                }
            }
        }
    })
