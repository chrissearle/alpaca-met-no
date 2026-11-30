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

        test("a Safe Site's page shows the Verdict, Nowcast freshness, Radar Coverage and effective settings") {
            appTest {
                pollAll(metNo.fixture("dry.json"))
                val page = client.get("/setup/v1/safetymonitor/2/setup").bodyAsText().compact()

                page shouldContain "verdict safe"
                page shouldContain "${timeTag("2026-11-30T13:47:52Z")}(4 min 8 s ago)" // Nowcast updated
                page shouldContain "Radar Coverage</th><td>ok"
                page shouldContain "45 minutes" // Cabin's own Look-ahead Window
                page shouldContain "above 0.5 mm/h"
                page shouldContain "5 minutes" // Cabin's own Dry Period
            }
        }

        test("a Site's page shows cloud cover apart from the Verdict, with the Locationforecast's freshness") {
            appTest {
                pollAll()
                val page = client.get("/setup/v1/safetymonitor/0/setup").bodyAsText().compact()

                page shouldContain "Cloud cover now</th><td>100.0 %"
                page shouldContain "${timeTag("2026-11-30T13:28:50Z")}(23 min 10 s ago)"
                page shouldContain "never affects Safe or Unsafe"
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
