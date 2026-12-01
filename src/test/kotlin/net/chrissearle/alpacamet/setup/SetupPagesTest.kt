package net.chrissearle.alpacamet.setup

import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import net.chrissearle.alpacamet.appTest

/** Pretty-printed HTML puts whitespace between tags; assertions shouldn't depend on layout. */
private fun String.compact() = replace(Regex(">\\s+<"), "><").replace(Regex(">\\s+"), ">").replace(Regex("\\s+<"), "<")

/** How the setup pages mark up an instant for the local-time script. */
private fun timeTag(iso: String) = """<time datetime="$iso">$iso</time>"""

class SetupPagesTest :
    FunSpec({
        test("/setup lists every Site with its Device Number, coordinates and Verdict") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                val response = client.get("/setup")

                response.status shouldBe HttpStatusCode.OK
                response.contentType()?.withoutParameters() shouldBe ContentType.Text.Html
                val page = response.bodyAsText().compact()
                page shouldContain "Home"
                page shouldContain "Cabin"
                page shouldContain "<td>2</td>"
                page shouldContain "59.91394, 10.75224"
                page shouldContain "Safe"
            }
        }

        test("a Site's page is titled with just its name, with the Verdict under Safety Monitor") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                val page = client.get("/setup/v1/safetymonitor/2/setup").bodyAsText().compact()

                page shouldContain "<h1>Cabin</h1>"
                page shouldContain "<h2>Safety Monitor</h2><p><span class=\"verdict safe\">Safe</span></p>"
            }
        }

        test("a Safe Site's page shows the Verdict, Nowcast freshness, Radar Coverage and effective settings") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                val page = client.get("/setup/v1/safetymonitor/2/setup").bodyAsText().compact()

                page shouldContain "verdict safe"
                page shouldContain "${timeTag("2026-11-30T13:47:52Z")}(4 min 8 s ago)" // Nowcast updated
                page shouldContain "Radar Coverage</th><td>OK"
                page shouldContain "45 minutes" // Cabin's own Look-ahead Window
                page shouldContain "above 0.5 mm/h"
                page shouldContain "5 minutes" // Cabin's own Dry Period
            }
        }

        test("a Site's page shows every Observing Conditions value with the product it came from") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                val page = client.get("/setup/v1/safetymonitor/0/setup").bodyAsText().compact()

                page shouldContain "<h2>Observing Conditions</h2>"
                page shouldContain "Temperature</th><td>3.0 °C</td><td>Nowcast"
                page shouldContain "Dew point</th><td>2.8 °C</td><td>Nowcast"
                page shouldContain "Wind gust</th><td>2.0 m/s</td><td>Nowcast"
                page shouldContain "Cloud cover</th><td>100.0 %</td><td>Location Forecast"
                page shouldContain
                    "Location Forecast updated</th><td>${timeTag("2026-11-30T13:28:50Z")}(23 min 10 s ago)"
                page shouldNotContain "Locationforecast"
            }
        }

        test("an Observing Conditions value neither product can give says why") {
            appTest {
                metNo.forecastHandler = metNo.status(HttpStatusCode.InternalServerError)
                pollAll(metNo.fixture("dry.json"))
                val page = client.get("/setup/v1/safetymonitor/0/setup").bodyAsText().compact()

                page shouldContain "Cloud cover</th><td>not available</td><td>No Location Forecast received yet"
            }
        }

        test("an Unsafe Site's page says why: rain") {
            appTest {
                pollAll(metNo.fixture("rain-in-window.json"))
                val page = client.get("/setup/v1/safetymonitor/0/setup").bodyAsText()

                page shouldContain "verdict unsafe"
                page shouldContain "Rain of 1.2 mm/h expected at ${timeTag("2026-11-30T14:10:00Z")}"
            }
        }

        test("instants are marked up so the browser can show them in the viewer's local time, reasons included") {
            appTest {
                pollAll(metNo.fixture("rain-in-window.json"))
                val page = client.get("/setup").bodyAsText()

                page shouldContain "expected at ${timeTag("2026-11-30T14:10:00Z")}, within"
                page shouldContain "Intl.DateTimeFormat"
            }
        }

        test("an Unsafe Site's page says why: Fail Closed") {
            appTest {
                pollAll(metNo.status(HttpStatusCode.ServiceUnavailable))
                val page = client.get("/setup/v1/observingconditions/0/setup").bodyAsText()

                page shouldContain "verdict unsafe"
                page shouldContain "No Nowcast received yet: met.no answered HTTP 503"
                page shouldContain "Last poll failure"
            }
        }

        test("an unknown Device Number or device type gets a clear not-found page") {
            appTest {
                val noSite = client.get("/setup/v1/safetymonitor/1/setup")
                noSite.status shouldBe HttpStatusCode.NotFound
                noSite.bodyAsText() shouldContain "no Site is configured for that Device Number"

                client.get("/setup/v1/telescope/0/setup").status shouldBe HttpStatusCode.NotFound
            }
        }

        context("every page credits MET Norway and says it is not affiliated, and has no forms") {
            withData("/setup", "/setup/v1/safetymonitor/0/setup", "/setup/v1/safetymonitor/9/setup") { path ->
                appTest {
                    val page = client.get(path).bodyAsText()

                    page shouldContain "MET Norway"
                    page shouldContain "CC BY 4.0"
                    page shouldContain "not affiliated"
                    page shouldNotContain "<form"
                }
            }
        }
    })
