package net.chrissearle.alpacamet.alpaca

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.chrissearle.alpacamet.alpacaGet
import net.chrissearle.alpacamet.appTest
import net.chrissearle.alpacamet.json

class ManagementTest :
    FunSpec({
        test("apiversions is [1]") {
            appTest {
                client.alpacaGet("/management/apiversions").json()["Value"]!!.jsonArray.map {
                    it.jsonPrimitive.int
                } shouldContainExactly
                    listOf(1)
            }
        }

        test("description names the server and its location") {
            appTest {
                val value = client.alpacaGet("/management/v1/description").json()["Value"]!!.jsonObject

                value["ServerName"]!!.jsonPrimitive.content shouldBe "alpaca-met-no"
                value["Location"]!!.jsonPrimitive.content shouldBe "Nordic area"
            }
        }

        test(
            "configureddevices lists both device types per Site, with gaps in numbering allowed"
        ) {
            appTest {
                val devices =
                    client
                        .alpacaGet(
                            "/management/v1/configureddevices"
                        ).json()["Value"]!!
                        .jsonArray
                        .map { it.jsonObject }

                devices.map {
                    it["DeviceType"]!!.jsonPrimitive.content to it["DeviceNumber"]!!.jsonPrimitive.int
                } shouldContainExactly
                    listOf(
                        "SafetyMonitor" to 0,
                        "ObservingConditions" to 0,
                        "SafetyMonitor" to 2,
                        "ObservingConditions" to 2
                    )
                devices.map { it["DeviceName"]!!.jsonPrimitive.content }.toSet() shouldBe
                    setOf("alpaca-met-no Home", "alpaca-met-no Cabin")
                devices.map { it["UniqueID"]!!.jsonPrimitive.content }.toSet().size shouldBe 4
            }
        }

        test("UniqueIDs are the same across restarts") {
            suspend fun uniqueIds(): List<String> {
                var ids = emptyList<String>()
                appTest {
                    ids =
                        client
                            .alpacaGet("/management/v1/configureddevices")
                            .json()["Value"]!!
                            .jsonArray
                            .map { it.jsonObject["UniqueID"]!!.jsonPrimitive.content }
                }
                return ids
            }

            uniqueIds() shouldContainExactly uniqueIds()
        }
    })
