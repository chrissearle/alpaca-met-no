package net.chrissearle.alpacamet.setup

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.html.respondHtml
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.html.FlowContent
import kotlinx.html.HTML
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.footer
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.head
import kotlinx.html.link
import kotlinx.html.meta
import kotlinx.html.p
import kotlinx.html.script
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.style
import kotlinx.html.table
import kotlinx.html.tbody
import kotlinx.html.td
import kotlinx.html.th
import kotlinx.html.thead
import kotlinx.html.time
import kotlinx.html.title
import kotlinx.html.tr
import kotlinx.html.unsafe
import net.chrissearle.alpacamet.alpaca.DeviceType
import net.chrissearle.alpacamet.alpaca.Product
import net.chrissearle.alpacamet.alpaca.Sensor
import net.chrissearle.alpacamet.alpaca.SiteWeather
import net.chrissearle.alpacamet.forecast.ForecastStates
import net.chrissearle.alpacamet.nowcast.SiteStates
import net.chrissearle.alpacamet.safety.Verdict
import net.chrissearle.alpacamet.safety.Verdicts
import net.chrissearle.alpacamet.site.DeviceNumber
import net.chrissearle.alpacamet.site.Site
import net.chrissearle.alpacamet.site.Sites
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val SECONDS_PER_MINUTE = 60

private const val NOT_AFFILIATED_TEXT =
    "alpaca-met-no is not affiliated with or endorsed by MET Norway, the ASCOM Initiative or the N.I.N.A. project."

private const val SITES_INTRO =
    "Point each N.I.N.A. profile's Safety Monitor (and Weather device) at the Device Number of the Site it is used at."

/**
 * Read-only Alpaca setup pages: which Device Number is which Site, and why a Site is Safe or Unsafe.
 * There are no forms - Sites live in the server's configuration.
 */
fun Application.configureSetupPages(
    sites: Sites,
    verdicts: Verdicts,
    states: SiteStates,
    forecasts: ForecastStates,
    clock: Clock
) {
    fun view(site: Site) =
        SiteView(
            site,
            verdicts.verdictFor(site),
            states,
            forecasts,
            SiteWeather(site, states, forecasts, clock),
            Instant.now(clock)
        )

    routing {
        get("/setup") {
            call.respondHtml { page("alpaca-met-no Sites") { sitesTable(sites.all.map(::view)) } }
        }

        get("/setup/v1/{deviceType}/{deviceNumber}/setup") {
            val type = DeviceType.fromUrl(call.parameters["deviceType"].orEmpty())
            val site = call.parameters["deviceNumber"]?.toIntOrNull()?.let { sites[DeviceNumber(it)] }

            if (type == null || site == null) {
                call.respondHtml(HttpStatusCode.NotFound) {
                    page("Not found") {
                        p {
                            +"There is no such device: no Site is configured for that Device Number. See the "
                            a("/setup") { +"list of Sites" }
                            +"."
                        }
                    }
                }
            } else {
                call.respondHtml { page(site.name) { siteDetails(view(site)) } }
            }
        }
    }
}

private class SiteView(
    val site: Site,
    val verdict: Verdict,
    states: SiteStates,
    forecasts: ForecastStates,
    weather: SiteWeather,
    val now: Instant
) {
    private val state = states[site.deviceNumber]
    private val forecastState = forecasts[site.deviceNumber]
    val readings = Sensor.entries.associateWith { weather.read(it) }
    val forecastUpdatedAt: Instant? = forecastState.forecast?.updatedAt?.truncatedTo(ChronoUnit.SECONDS)
    val forecastFailure: String? = forecastState.lastFailure
    val updatedAt: Instant? = state.nowcast?.updatedAt?.truncatedTo(ChronoUnit.SECONDS)
    val lastSuccessAt: Instant? = state.lastSuccessAt?.truncatedTo(ChronoUnit.SECONDS)
    val radarCoverage: String =
        state.nowcast?.radarCoverage?.let { if (it.isOk) "OK" else it.value } ?: "unknown"
    val lastFailure: String? = state.lastFailure
}

private fun HTML.page(
    heading: String,
    content: FlowContent.() -> Unit
) {
    head {
        meta(charset = "utf-8")
        meta(name = "viewport", content = "width=device-width, initial-scale=1")
        title(heading)
        link(rel = "icon", href = "data:,") // no favicon: stops the browser asking for /favicon.ico
        style { unsafe { +STYLE } }
    }
    body {
        h1 { +heading }
        content()
        footer {
            p {
                +"Weather data from "
                a("https://www.met.no/") { +"MET Norway" }
                +" ("
                a("https://api.met.no/") { +"api.met.no" }
                +"), licensed under "
                a("https://creativecommons.org/licenses/by/4.0/") { +"CC BY 4.0" }
                +"."
            }
            p {
                +NOT_AFFILIATED_TEXT
            }
        }
        script { unsafe { +LOCAL_TIME_SCRIPT } }
    }
}

private fun FlowContent.sitesTable(views: List<SiteView>) {
    p {
        +SITES_INTRO
    }
    table {
        thead {
            tr {
                th { +"Device Number" }
                th { +"Site" }
                th { +"Coordinates" }
                th { +"Verdict" }
                th { +"Why" }
            }
        }
        tbody {
            views.forEach { view ->
                tr {
                    td { +view.site.deviceNumber.toString() }
                    td { a("/setup/v1/safetymonitor/${view.site.deviceNumber}/setup") { +view.site.name } }
                    td { +view.site.coordinates() }
                    td { verdictBadge(view.verdict) }
                    td { withTimes(view.verdict.reason) }
                }
            }
        }
    }
}

private fun FlowContent.siteDetails(view: SiteView) {
    val settings = view.site.safety
    section {
        h2 { +"Safety Monitor" }
        p { verdictBadge(view.verdict) }
        p { withTimes(view.verdict.reason) }
        table {
            tbody {
                row("Device Number", view.site.deviceNumber.toString())
                row("Coordinates", view.site.coordinates())
                timeRow("Nowcast updated", view.updatedAt, view.now, "no Nowcast yet")
                timeRow("Last successful poll", view.lastSuccessAt, view.now, "none yet")
                view.lastFailure?.let { row("Last poll failure", it) }
                row("Radar Coverage", view.radarCoverage)
                row("Look-ahead Window", "${settings.lookAheadMinutes} minutes")
                row("Rain threshold", "above ${settings.rainThresholdMmPerHour} mm/h")
                row("Dry Period", "${settings.dryPeriodMinutes} minutes")
                row("Stale after", "${settings.staleAfterMinutes} minutes")
            }
        }
    }
    section {
        h2 { +"Observing Conditions" }
        table {
            thead {
                tr {
                    th { +"Sensor" }
                    th { +"Value" }
                    th { +"From" }
                }
            }
            tbody {
                view.readings.forEach { (sensor, reading) ->
                    tr {
                        th { +sensor.label }
                        reading.fold(
                            { failure ->
                                td { +"not available" }
                                td { withTimes(failure.message) }
                            },
                            { value ->
                                td { +"${"%.1f".format(Locale.ROOT, value.value)} ${sensor.unit}" }
                                td { +value.product.displayName }
                            }
                        )
                    }
                }
            }
        }
        table {
            tbody {
                val forecastName = Product.Locationforecast.displayName
                timeRow("$forecastName updated", view.forecastUpdatedAt, view.now, "no $forecastName yet")
                view.forecastFailure?.let { row("Last $forecastName failure", it) }
            }
        }
    }
    p { a("/setup") { +"All Sites" } }
}

private fun kotlinx.html.TBODY.row(
    label: String,
    value: String
) = tr {
    th { +label }
    td { +value }
}

/** An instant and how long ago it was, or [none] when there isn't one yet. */
private fun kotlinx.html.TBODY.timeRow(
    label: String,
    at: Instant?,
    now: Instant,
    none: String
) = tr {
    th { +label }
    td {
        if (at == null) {
            +none
        } else {
            instant(at.toString())
            +" (${age(at, now)} ago)"
        }
    }
}

/** UTC in the HTML; [LOCAL_TIME_SCRIPT] shows it in the viewer's own time zone. */
private fun FlowContent.instant(iso: String) =
    time {
        attributes["datetime"] = iso
        +iso
    }

/** Text such as a Verdict's reason, with each instant in it marked up by [instant]. */
private fun FlowContent.withTimes(text: String) {
    var last = 0
    INSTANT_IN_TEXT.findAll(text).forEach { match ->
        +text.substring(last, match.range.first)
        instant(match.value)
        last = match.range.last + 1
    }
    +text.substring(last)
}

private val INSTANT_IN_TEXT = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?Z""")

private fun FlowContent.verdictBadge(verdict: Verdict) =
    when (verdict) {
        is Verdict.Safe -> span("verdict safe") { +"Safe" }
        is Verdict.Unsafe -> span("verdict unsafe") { +"Unsafe" }
    }

private fun Site.coordinates() = "$latitude, $longitude"

private fun age(
    since: Instant,
    now: Instant
): String {
    val seconds = Duration.between(since.truncatedTo(ChronoUnit.SECONDS), now.truncatedTo(ChronoUnit.SECONDS)).seconds
    return "${seconds / SECONDS_PER_MINUTE} min ${seconds % SECONDS_PER_MINUTE} s"
}

private val STYLE =
    """
    :root { color-scheme: light dark; font-family: system-ui, sans-serif; }
    body { max-width: 60rem; margin: 2rem auto; padding: 0 1rem; line-height: 1.5; }
    table { border-collapse: collapse; width: 100%; margin-bottom: 1rem; }
    th, td { text-align: left; padding: .4rem .6rem; border-bottom: 1px solid #8884; vertical-align: top; }
    .verdict { font-weight: 600; padding: .1rem .5rem; border-radius: .3rem; }
    .safe { background: #1a7f3733; }
    .unsafe { background: #cf222e33; }
    footer { margin-top: 2rem; font-size: .85rem; opacity: .8; }
    """.trimIndent()

/**
 * Rewrites every `<time datetime>` into the viewer's local time, keeping the UTC value as a tooltip. Without
 * JavaScript the page still reads correctly, just in UTC.
 */
private val LOCAL_TIME_SCRIPT =
    """
    const format = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "long" });
    document.querySelectorAll("time[datetime]").forEach((el) => {
      const at = new Date(el.dateTime);
      if (!isNaN(at)) { el.title = el.dateTime; el.textContent = format.format(at); }
    });
    """.trimIndent()
