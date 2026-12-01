package net.chrissearle.alpacamet.alpaca

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.chrissearle.alpacamet.AppTestContext
import net.chrissearle.alpacamet.FIXTURE_NOW
import net.chrissearle.alpacamet.HOME
import net.chrissearle.alpacamet.alpacaGet
import net.chrissearle.alpacamet.alpacaPut
import net.chrissearle.alpacamet.appTest
import net.chrissearle.alpacamet.httpDate
import net.chrissearle.alpacamet.isSafe
import net.chrissearle.alpacamet.json
import kotlin.time.Duration.Companion.minutes

private const val WEATHER = "/api/v1/observingconditions/0"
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

// overcast.json: Locationforecast updated 13:28:50, hourly steps from 13:00, all 100 % cloud.
// clearing.json: the same, but 40 % at 14:00 and 5 % at 15:00. The clock starts at 13:52.
class CloudCoverTest :
    FunSpec({
        test("CloudCover is the cloud area fraction of the Locationforecast step covering now") {
            appTest {
                pollAll()
                weather("cloudcover").value shouldBe 100.0
            }
        }

        test("CloudCover changes at the hourly step boundary, with no interpolation") {
            appTest {
                pollForecasts(metNo.forecastFixture("clearing.json"))

                weather("cloudcover").value shouldBe 100.0 // 13:52, in the 13:00 step
                at("14:00")
                weather("cloudcover").value shouldBe 40.0
                at("14:59")
                weather("cloudcover").value shouldBe 40.0
                at("15:00")
                weather("cloudcover").value shouldBe 5.0
            }
        }

        test("a stale Locationforecast makes CloudCover an error, and changes nothing else") {
            appTest {
                pollAll()
                at("15:53") // over 2 hours since the Locationforecast was fetched
                metNo.forecastHandler = metNo.status(HttpStatusCode.ServiceUnavailable)
                pollAll() // the Nowcast is fresh again; the Locationforecast fails

                weather("cloudcover").errorNumber shouldBe INVALID_OPERATION
                client.isSafe(HOME) shouldBe true
            }
        }

        test("a Locationforecast failure with a good Nowcast leaves the Verdict and other values alone") {
            appTest {
                metNo.forecastHandler = metNo.status(HttpStatusCode.InternalServerError)
                pollAll()

                weather("cloudcover").errorNumber shouldBe INVALID_OPERATION
                weather("temperature").value shouldBe 3.0
                client.isSafe(HOME) shouldBe true
            }
        }

        test("a 304 Not Modified counts as a fresh Locationforecast poll") {
            appTest {
                pollForecasts(metNo.forecastFixture("overcast.json", lastModified = FIXTURE_NOW))
                clock.advance(90.minutes)
                pollForecasts(metNo.notModified)
                clock.advance(60.minutes) // 150 minutes since the 200, 60 since the 304

                weather("cloudcover").value shouldBe 100.0
            }
        }

        test("Locationforecast requests use compact, the User-Agent, 4-decimal coordinates and If-Modified-Since") {
            appTest {
                pollForecasts(metNo.forecastFixture("overcast.json", lastModified = FIXTURE_NOW))
                pollForecasts(metNo.notModified)

                val first = metNo.forecastRequests.first()
                first.url.encodedPath shouldBe "/weatherapi/locationforecast/2.0/compact"
                first.headers[HttpHeaders.UserAgent] shouldBe "alpaca-met-no-test/1.0 test@example.com"
                first.url.parameters["lat"] shouldBe "59.9139"
                first.url.parameters["lon"] shouldBe "10.7522"
                first.headers[HttpHeaders.IfModifiedSince] shouldBe null
                metNo.forecastRequests.last().headers[HttpHeaders.IfModifiedSince] shouldBe FIXTURE_NOW.httpDate()
            }
        }

        test("TimeSinceLastUpdate and SensorDescription for CloudCover refer to the Location Forecast") {
            appTest {
                pollAll()

                // 13:52:00 - 13:28:50
                weather("timesincelastupdate", "SensorName" to "CloudCover").value shouldBe 1390.0
                weather(
                    "sensordescription",
                    "SensorName" to "CloudCover"
                )["Value"]!!.jsonPrimitive.content shouldContain
                    "Location Forecast"
            }
        }

        test("TimeSinceLastUpdate for any sensor is the most recently updated source") {
            appTest {
                pollAll()
                weather("timesincelastupdate", "SensorName" to "").value shouldBe 248.0 // the Nowcast, 13:47:52
            }
            appTest {
                metNo.handler = metNo.status(HttpStatusCode.InternalServerError)
                pollAll() // no Nowcast at all, only the Locationforecast

                weather("timesincelastupdate", "SensorName" to "").value shouldBe 1390.0
            }
        }

        test("DeviceState includes CloudCover") {
            appTest {
                pollAll()

                weather(
                    "devicestate"
                )["Value"]!!.jsonArray.map { it.jsonObject["Name"]!!.jsonPrimitive.content } shouldContain
                    "CloudCover"
            }
        }

        test("readiness waits only for the Nowcast, not the Locationforecast") {
            appTest {
                pollNowcasts()
                client.get("/health/ready").status shouldBe HttpStatusCode.OK
            }
        }

        test("the Locationforecast is polled between 10 and 60 minutes, following Expires") {
            appTest {
                pollForecastSite(
                    metNo.forecastFixture("overcast.json", expires = FIXTURE_NOW.plusSeconds(1800))
                ) shouldBe
                    30.minutes
                pollForecastSite(metNo.forecastFixture("overcast.json", expires = FIXTURE_NOW.plusSeconds(60))) shouldBe
                    10.minutes
                pollForecastSite(metNo.forecastFixture("overcast.json")) shouldBe 60.minutes
            }
        }
    })
