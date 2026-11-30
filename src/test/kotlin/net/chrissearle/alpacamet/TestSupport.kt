package net.chrissearle.alpacamet

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.headersOf
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.config.mergeWith
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.chrissearle.alpacamet.safety.Verdict
import java.net.SocketTimeoutException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.time.Duration
import kotlin.time.toJavaDuration

const val SITES_CONFIG = "config/sites.yaml"

/** The time the recorded fixtures are made for: inside their first 5-minute step. */
val FIXTURE_NOW: Instant = Instant.parse("2026-11-30T13:52:00Z")

const val HOME = "/api/v1/safetymonitor/0"
const val CABIN = "/api/v1/safetymonitor/2"

class MutableClock(
    var instant: Instant
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = instant

    fun advance(by: Duration) {
        instant = instant.plus(by.toJavaDuration())
    }
}

typealias MetNoHandler = suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData

/**
 * A stand-in for api.met.no: answers each product with whatever the test sets, and records every request it gets.
 * [handler] answers the Nowcast, [forecastHandler] the Locationforecast.
 */
class FakeMetNo {
    val requests = mutableListOf<HttpRequestData>()

    val nowcastRequests get() = requests.filter { "/nowcast/" in it.url.encodedPath }

    val forecastRequests get() = requests.filter { "/locationforecast/" in it.url.encodedPath }

    var handler: MetNoHandler = fixture("dry.json")

    var forecastHandler: MetNoHandler = forecastFixture("overcast.json")

    val engine =
        MockEngine { request ->
            requests += request
            if ("/locationforecast/" in request.url.encodedPath) forecastHandler(request) else handler(request)
        }

    fun fixture(
        name: String,
        lastModified: Instant? = null,
        expires: Instant? = null
    ): MetNoHandler = recorded("/nowcast/$name", lastModified, expires)

    fun forecastFixture(
        name: String,
        lastModified: Instant? = null,
        expires: Instant? = null
    ): MetNoHandler = recorded("/locationforecast/$name", lastModified, expires)

    private fun recorded(
        path: String,
        lastModified: Instant?,
        expires: Instant?
    ): MetNoHandler =
        {
            val headers =
                listOfNotNull(
                    HttpHeaders.ContentType to listOf("application/json"),
                    lastModified?.let { time -> HttpHeaders.LastModified to listOf(time.httpDate()) },
                    expires?.let { time -> HttpHeaders.Expires to listOf(time.httpDate()) }
                )
            respond(loadFixture(path), HttpStatusCode.OK, headersOf(*headers.toTypedArray()))
        }

    fun status(code: HttpStatusCode): MetNoHandler = { respond("", code) }

    val notModified: MetNoHandler = { respond("", HttpStatusCode.NotModified) }

    val timeout: MetNoHandler = { throw SocketTimeoutException("simulated timeout") }
}

fun Instant.httpDate(): String = DateTimeFormatter.RFC_1123_DATE_TIME.format(atZone(ZoneOffset.UTC))

fun loadFixture(path: String): String = FakeMetNo::class.java.getResource(path)!!.readText()

/** What a test can do with the running application. */
class AppTestContext(
    private val builder: ApplicationTestBuilder,
    val clock: MutableClock,
    val metNo: FakeMetNo,
    private val runtime: () -> Runtime
) {
    val client: HttpClient get() = builder.client

    suspend fun startApplication() = builder.startApplication()

    /** Runs one poll cycle of both MET Norway products for every Site against the fake met.no. */
    suspend fun pollAll() {
        builder.startApplication()
        runtime().poller.pollAll()
        runtime().forecastPoller.pollAll()
    }

    /** Runs one Nowcast poll cycle only. */
    suspend fun pollNowcasts() {
        builder.startApplication()
        runtime().poller.pollAll()
    }

    /** Polls one Site's Locationforecast and returns how long the poller would wait before the next poll. */
    suspend fun pollForecastSite(
        handler: MetNoHandler,
        deviceNumber: Int = 0
    ): Duration {
        metNo.forecastHandler = handler
        builder.startApplication()
        return runtime().forecastPoller.poll(runtime().sites.all.first { it.deviceNumber.value == deviceNumber })
    }

    /** Runs one Locationforecast poll cycle only, with [handler] answering. */
    suspend fun pollForecasts(handler: MetNoHandler) {
        metNo.forecastHandler = handler
        builder.startApplication()
        runtime().forecastPoller.pollAll()
    }

    suspend fun pollAll(handler: MetNoHandler) {
        metNo.handler = handler
        pollAll()
    }

    /** The Site's current Verdict, including its reason (which the setup pages will show). */
    suspend fun verdict(deviceNumber: Int = 0): Verdict {
        builder.startApplication()
        return runtime().verdicts.verdictFor(runtime().sites.all.first { it.deviceNumber.value == deviceNumber })
    }

    /** Moves the clock to [time] (HH:mm on the fixture's day, UTC). */
    fun at(time: String) {
        clock.instant = Instant.parse("2026-11-30T$time:00Z")
    }

    /** Polls one Site with [handler] answering, and returns how long the poller would wait before the next poll. */
    suspend fun pollSite(
        handler: MetNoHandler,
        deviceNumber: Int = 0
    ): Duration {
        metNo.handler = handler
        builder.startApplication()
        val site = runtime().sites.all.first { it.deviceNumber.value == deviceNumber }
        return runtime().poller.poll(site)
    }
}

/** Runs the real application with a config from test resources, a fake met.no and a clock the test controls. */
fun appTest(
    configResource: String = SITES_CONFIG,
    overrides: Map<String, String> = emptyMap(),
    block: suspend AppTestContext.() -> Unit
) = testApplication {
    val clock = MutableClock(FIXTURE_NOW)
    val metNo = FakeMetNo()
    var runtime: Runtime? = null

    environment { config = ApplicationConfig(configResource).mergeWith(MapApplicationConfig(overrides.toList())) }
    application {
        runtime = alpacaMet(Dependencies(clock = clock, httpEngine = { metNo.engine }, startPolling = false))
    }

    AppTestContext(this, clock, metNo) { runtime!! }.block()
}

suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject

suspend fun HttpClient.alpacaGet(
    path: String,
    vararg query: Pair<String, Any>
): HttpResponse =
    get(
        path +
            query.joinToString(prefix = if (query.isEmpty()) "" else "?", separator = "&") {
                "${it.first}=${it.second}"
            }
    )

suspend fun HttpClient.alpacaPut(
    path: String,
    vararg form: Pair<String, Any>
): HttpResponse =
    put(path) {
        setBody(FormDataContent(Parameters.build { form.forEach { (name, value) -> append(name, value.toString()) } }))
    }

/** Connects [clientId] to the SafetyMonitor at [device] and returns its IsSafe. */
suspend fun HttpClient.isSafe(
    device: String,
    clientId: Int = 1
): Boolean {
    alpacaPut("$device/connect", "ClientID" to clientId)
    return alpacaGet("$device/issafe", "ClientID" to clientId).json()["Value"]!!.jsonPrimitive.boolean
}
