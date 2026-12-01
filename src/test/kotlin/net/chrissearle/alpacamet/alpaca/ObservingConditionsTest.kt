package net.chrissearle.alpacamet.alpaca

import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.chrissearle.alpacamet.AppTestContext
import net.chrissearle.alpacamet.HOME
import net.chrissearle.alpacamet.alpacaGet
import net.chrissearle.alpacamet.alpacaPut
import net.chrissearle.alpacamet.appTest
import net.chrissearle.alpacamet.isSafe
import net.chrissearle.alpacamet.json
import kotlin.time.Duration.Companion.minutes

private const val WEATHER = "/api/v1/observingconditions/0"
private const val NOT_IMPLEMENTED = 0x400
private const val INVALID_VALUE = 0x401
private const val NOT_CONNECTED = 0x407
private const val INVALID_OPERATION = 0x40B

private suspend fun AppTestContext.weather(
    member: String,
    vararg query: Pair<String, Any>
): JsonObject {
    client.alpacaPut("$WEATHER/connect", "ClientID" to 1)
    return client.alpacaGet("$WEATHER/$member", "ClientID" to 1, *query).json()
}

private val JsonObject.value get() = this["Value"]!!.jsonPrimitive.double
private val JsonObject.errorNumber get() = this["ErrorNumber"]!!.jsonPrimitive.int

// dry.json's first step (13:50): 3.0 °C, 98.7 %, wind 0.5 m/s gusting 2.0 from 234.7°; updated_at 13:47:52.
// overcast.json's 13:00 step (the default Locationforecast): 3.0 °C, 97.1 %, wind 0.6 m/s from 309°, no gusts, 0.0 mm
// in the hour; updated_at 13:28:50. rain-now.json is the same with 0.7 mm in that hour.
class ObservingConditionsTest :
    FunSpec({
        test("values come from the current Nowcast step, in Alpaca units") {
            appTest {
                pollAll(metNo.fixture("dry.json"))

                weather("temperature").value shouldBe 3.0
                weather("humidity").value shouldBe 98.7
                weather("windspeed").value shouldBe 0.5
                weather("windgust").value shouldBe 2.0
                weather("winddirection").value shouldBe 234.7
                weather("rainrate").value shouldBe 0.0
                weather("dewpoint").value shouldBe (2.815 plusOrMinus 0.001)
            }
        }

        test("RainRate follows the step covering now") {
            appTest {
                at("14:12")
                pollAll(metNo.fixture("rain-in-window.json")) // 1.2 mm/h in the 14:10 step

                weather("rainrate").value shouldBe 1.2
            }
        }

        test("with Radar Coverage temporarily unavailable, RainRate falls back to the Locationforecast") {
            appTest {
                metNo.forecastHandler = metNo.forecastFixture("rain-now.json")
                pollAll(metNo.fixture("radar-unavailable.json"))

                weather("rainrate").value shouldBe 0.7 // the Locationforecast's 13:00 hour
                weather("humidity").value shouldBe 98.7 // still the Nowcast's
            }
        }

        test("outside radar coverage, RainRate comes from the Locationforecast and the rest from the Nowcast") {
            appTest {
                metNo.forecastHandler = metNo.forecastFixture("rain-now.json")
                pollAll(metNo.fixture("no-coverage.json"))

                weather("rainrate").value shouldBe 0.7
                weather("timesincelastupdate", "SensorName" to "RainRate").value shouldBe 1390.0 // 13:28:50
                weather("humidity").value shouldBe 98.7
                weather("timesincelastupdate", "SensorName" to "Humidity").value shouldBe 248.0 // 13:47:52
            }
        }

        test("the Locationforecast's rain never reaches the Verdict") {
            appTest {
                metNo.forecastHandler = metNo.forecastFixture("rain-now.json")
                pollAll(metNo.fixture("no-coverage.json"))
                client.isSafe(HOME) shouldBe true // ADR-0002: no Radar Coverage is Safe

                pollAll(metNo.fixture("radar-unavailable.json"))
                client.isSafe(HOME) shouldBe false // an outage still Fails Closed
            }
        }

        test("with a stale Nowcast, values the Locationforecast has come from it") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                clock.advance(16.minutes) // the Nowcast is stale; the Locationforecast is still fresh

                // 14:08, so the Locationforecast's 14:00 step: wind 0.4 m/s from 86°
                weather("windspeed").value shouldBe 0.4
                weather("winddirection").value shouldBe 86.0
                weather("timesincelastupdate", "SensorName" to "Humidity").value shouldBe 2350.0 // since 13:28:50
                weather("windgust").errorNumber shouldBe INVALID_OPERATION // only the Nowcast has gusts
            }
        }

        test("with neither product usable, sensor values are an Alpaca error giving both reasons, never made up") {
            appTest {
                weather("temperature").errorNumber shouldBe INVALID_OPERATION // nothing polled yet

                metNo.forecastHandler = metNo.status(HttpStatusCode.InternalServerError)
                pollAll(metNo.fixture("dry.json"))
                clock.advance(16.minutes)

                val error = weather("temperature")
                error.errorNumber shouldBe INVALID_OPERATION
                error["ErrorMessage"]!!.jsonPrimitive.content shouldContain "Nowcast is stale"
                error["ErrorMessage"]!!.jsonPrimitive.content shouldContain "No Location Forecast"
            }
        }

        test("sensor values need a connected client") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                client.alpacaGet("$WEATHER/temperature", "ClientID" to 9).json().errorNumber shouldBe NOT_CONNECTED
            }
        }

        context("values the Nowcast doesn't provide are NotImplemented") {
            withData("pressure", "skybrightness", "skyquality", "skytemperature", "starfwhm") { member ->
                appTest {
                    pollAll(metNo.fixture("dry.json"))
                    weather(member).errorNumber shouldBe NOT_IMPLEMENTED
                }
            }
        }

        test("AveragePeriod is 0 and only accepts 0") {
            appTest {
                weather("averageperiod").value shouldBe 0.0
                client
                    .alpacaPut(
                        "$WEATHER/averageperiod",
                        "ClientID" to 1,
                        "AveragePeriod" to 0
                    ).json()
                    .errorNumber shouldBe
                    0
                client
                    .alpacaPut(
                        "$WEATHER/averageperiod",
                        "ClientID" to 1,
                        "AveragePeriod" to 1
                    ).json()
                    .errorNumber shouldBe
                    INVALID_VALUE
            }
        }

        test("TimeSinceLastUpdate is the age in seconds of the product the value came from") {
            appTest {
                pollAll(metNo.fixture("dry.json")) // updated 13:47:52, now 13:52:00

                weather("timesincelastupdate", "SensorName" to "").value shouldBe 248.0
                weather("timesincelastupdate", "SensorName" to "Temperature").value shouldBe 248.0
                weather("timesincelastupdate", "SensorName" to "Pressure").errorNumber shouldBe NOT_IMPLEMENTED
                weather("timesincelastupdate", "SensorName" to "Bogus").errorNumber shouldBe INVALID_VALUE
            }
        }

        test("SensorDescription credits MET Norway for the values it provides") {
            appTest {
                weather("sensordescription", "SensorName" to "RainRate")["Value"]!!.jsonPrimitive.content shouldContain
                    "MET Norway"
                weather("sensordescription", "SensorName" to "Pressure").errorNumber shouldBe NOT_IMPLEMENTED
            }
        }

        test("Refresh does nothing, and InterfaceVersion is 2") {
            appTest {
                client.alpacaPut("$WEATHER/connect", "ClientID" to 1)
                client.alpacaPut("$WEATHER/refresh", "ClientID" to 1).json().errorNumber shouldBe 0
                weather("interfaceversion")["Value"]!!.jsonPrimitive.int shouldBe 2
            }
        }

        test("DeviceState reports the available values and a TimeStamp") {
            appTest {
                pollAll(metNo.fixture("dry.json"))

                val names =
                    weather(
                        "devicestate"
                    )["Value"]!!.jsonArray.map { it.jsonObject["Name"]!!.jsonPrimitive.content }
                names shouldContainAll
                    listOf("RainRate", "Temperature", "Humidity", "DewPoint", "WindSpeed", "TimeStamp")
            }
        }

        test("dew point by the Magnus formula matches a known value") {
            dewPoint(temperature = 20.0, relativeHumidity = 50.0) shouldBe (9.26 plusOrMinus 0.01)
        }
    })
