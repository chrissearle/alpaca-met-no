package net.chrissearle.alpacamet.safety

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.chrissearle.alpacamet.CABIN
import net.chrissearle.alpacamet.FIXTURE_NOW
import net.chrissearle.alpacamet.FakeMetNo
import net.chrissearle.alpacamet.HOME
import net.chrissearle.alpacamet.MetNoHandler
import net.chrissearle.alpacamet.alpacaGet
import net.chrissearle.alpacamet.appTest
import net.chrissearle.alpacamet.httpDate
import net.chrissearle.alpacamet.isSafe
import net.chrissearle.alpacamet.json
import kotlin.time.Duration.Companion.minutes

class NowcastVerdictTest :
    FunSpec({
        context("rain in the Nowcast") {
            test("a dry Look-ahead Window is Safe") {
                appTest {
                    pollAll(metNo.fixture("dry.json"))
                    client.isSafe(HOME) shouldBe true
                }
            }

            test("rain above the threshold within the Look-ahead Window is Unsafe") {
                appTest {
                    pollAll(metNo.fixture("rain-in-window.json"))
                    client.isSafe(HOME) shouldBe false
                }
            }

            test("rain only beyond the Look-ahead Window doesn't count, and a per-Site window override applies") {
                appTest {
                    pollAll(metNo.fixture("rain-beyond-window.json"))

                    client.isSafe(HOME) shouldBe true // 30 minute window
                    client.isSafe(CABIN) shouldBe false // 45 minute window
                }
            }

            test("rain exactly at the threshold doesn't count") {
                appTest {
                    pollAll(metNo.fixture("rain-at-threshold.json"))

                    client.isSafe(CABIN) shouldBe true // threshold 0.5, rain 0.5
                    client.isSafe(HOME) shouldBe false // threshold 0.0
                }
            }

            test("rain that has passed no longer counts") {
                appTest {
                    pollAll(metNo.fixture("rain-in-window.json")) // rain at 14:10
                    clock.advance(25.minutes) // 14:17 - the 14:10 step has ended
                    pollAll() // fresh poll, same Nowcast, so staleness isn't what's tested

                    client.isSafe(HOME) shouldBe true
                }
            }

            test("every client on the same Site sees the same Verdict") {
                appTest {
                    pollAll(metNo.fixture("rain-in-window.json"))

                    client.isSafe(HOME, clientId = 1) shouldBe false
                    client.isSafe(HOME, clientId = 2) shouldBe false
                }
            }

            test("DeviceState reports the Verdict") {
                appTest {
                    pollAll(metNo.fixture("dry.json"))
                    client.isSafe(HOME)

                    val state = client.alpacaGet("$HOME/devicestate", "ClientID" to 1).json()["Value"]!!.jsonArray
                    state[0].jsonObject["Value"]!!.jsonPrimitive.boolean shouldBe true
                }
            }
        }

        context("Fail Closed") {
            test("no Nowcast yet is Unsafe") {
                appTest {
                    client.isSafe(HOME) shouldBe false
                }
            }

            test("Radar Coverage that isn't ok is Unsafe") {
                appTest {
                    pollAll(metNo.fixture("radar-unavailable.json"))
                    client.isSafe(HOME) shouldBe false
                }
            }

            test("a Site outside radar coverage is Unsafe because of Radar Coverage, not a parse failure") {
                appTest {
                    pollAll(metNo.fixture("no-coverage.json")) // no precipitation_rate at all
                    client.isSafe(HOME) shouldBe false
                    client.get("/setup").bodyAsText() shouldContain "Radar Coverage is 'no coverage'"
                }
            }

            test("an HTTP error, a timeout or an unparseable body with no earlier Nowcast is Unsafe") {
                val failures: List<(FakeMetNo) -> MetNoHandler> =
                    listOf(
                        { it.status(HttpStatusCode.InternalServerError) },
                        { it.timeout },
                        { it.fixture("malformed.json") }
                    )
                failures.forEach { failure ->
                    appTest {
                        pollAll(failure(metNo))
                        client.isSafe(HOME) shouldBe false
                    }
                }
            }

            test("a failed poll keeps the last good Nowcast until it is stale") {
                appTest {
                    pollAll(metNo.fixture("dry.json"))

                    clock.advance(5.minutes)
                    pollAll(metNo.status(HttpStatusCode.ServiceUnavailable))
                    client.isSafe(HOME) shouldBe true

                    clock.advance(11.minutes) // 16 minutes since the last success
                    client.isSafe(HOME) shouldBe false
                }
            }

            test("a Nowcast older than the staleness limit is Unsafe") {
                appTest {
                    pollAll(metNo.fixture("dry.json"))

                    clock.advance(15.minutes)
                    client.isSafe(HOME) shouldBe true

                    clock.advance(1.minutes)
                    client.isSafe(HOME) shouldBe false
                }
            }

            test("a 304 Not Modified counts as a fresh, successful poll") {
                appTest {
                    pollAll(metNo.fixture("dry.json", lastModified = FIXTURE_NOW))

                    clock.advance(10.minutes)
                    pollAll(metNo.notModified)

                    clock.advance(10.minutes) // 20 minutes since the 200, 10 since the 304
                    client.isSafe(HOME) shouldBe true
                }
            }
        }

        context("requests to met.no") {
            test("carry the configured User-Agent and coordinates rounded to 4 decimals") {
                appTest {
                    pollAll()

                    val home = metNo.nowcastRequests.first()
                    home.headers[HttpHeaders.UserAgent] shouldBe "alpaca-met-no-test/1.0 test@example.com"
                    home.url.encodedPath shouldBe "/weatherapi/nowcast/2.0/complete"
                    home.url.parameters["lat"] shouldBe "59.9139"
                    home.url.parameters["lon"] shouldBe "10.7522"
                }
            }

            test("send If-Modified-Since only once a Last-Modified is known") {
                appTest {
                    pollAll(metNo.fixture("dry.json", lastModified = FIXTURE_NOW))
                    pollAll(metNo.notModified)

                    metNo.nowcastRequests.first().headers[HttpHeaders.IfModifiedSince] shouldBe null
                    metNo.nowcastRequests.last().headers[HttpHeaders.IfModifiedSince] shouldBe FIXTURE_NOW.httpDate()
                }
            }
        }
    })
