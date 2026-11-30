package net.chrissearle.alpacamet

import arrow.core.getOrElse
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.cio.EngineMain
import net.chrissearle.alpacamet.alpaca.Devices
import net.chrissearle.alpacamet.alpaca.ServerTransactions
import net.chrissearle.alpacamet.alpaca.configureAlpacaRouting
import net.chrissearle.alpacamet.alpaca.configureManagementRouting
import net.chrissearle.alpacamet.config.InvalidConfiguration
import net.chrissearle.alpacamet.config.toAppConfig
import net.chrissearle.alpacamet.discovery.AlpacaDiscovery
import net.chrissearle.alpacamet.forecast.ForecastStates
import net.chrissearle.alpacamet.forecast.LocationforecastClient
import net.chrissearle.alpacamet.forecast.LocationforecastPoller
import net.chrissearle.alpacamet.nowcast.NowcastClient
import net.chrissearle.alpacamet.nowcast.NowcastPoller
import net.chrissearle.alpacamet.nowcast.SiteStates
import net.chrissearle.alpacamet.safety.NowcastVerdicts
import net.chrissearle.alpacamet.safety.Verdicts
import net.chrissearle.alpacamet.setup.configureSetupPages
import net.chrissearle.alpacamet.site.Sites
import java.time.Clock

/** Environment variable naming the user's config file (Sites, met.no User-Agent, safety settings). */
const val CONFIG_ENV = "ALPACA_MET_CONFIG"

private const val REQUEST_TIMEOUT_MILLIS = 10_000L

/**
 * When [CONFIG_ENV] is set (and no -config was given), the user's file is merged over the packaged
 * application.yaml, so it only needs the settings that matter to them - not Ktor's own settings.
 */
fun main(args: Array<String>): Unit = EngineMain.main(withUserConfig(args, System.getenv(CONFIG_ENV)))

internal fun withUserConfig(
    args: Array<String>,
    userConfig: String?
): Array<String> =
    if (userConfig.isNullOrBlank() || args.any { it.startsWith("-config=") }) {
        args
    } else {
        args + arrayOf("-config=application.yaml", "-config=$userConfig")
    }

/** What differs between production and tests: time, the met.no HTTP engine, and whether polling runs by itself. */
class Dependencies(
    val clock: Clock = Clock.systemUTC(),
    val httpEngine: () -> HttpClientEngine = { CIO.create() },
    val startPolling: Boolean = true
)

/** Handles to the running application that tests drive directly. */
class Runtime(
    val sites: Sites,
    val poller: NowcastPoller,
    val forecastPoller: LocationforecastPoller,
    val states: SiteStates,
    val verdicts: Verdicts
)

fun Application.module() {
    alpacaMet(Dependencies())
}

fun Application.alpacaMet(dependencies: Dependencies): Runtime {
    val config = environment.config.toAppConfig().getOrElse { throw InvalidConfiguration(it) }

    val httpClient =
        HttpClient(dependencies.httpEngine()) {
            expectSuccess = false
            install(UserAgent) { agent = config.userAgent }
            install(HttpTimeout) { requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS }
        }
    monitor.subscribe(ApplicationStopped) { httpClient.close() }

    val states = SiteStates()
    val verdicts = NowcastVerdicts(states, dependencies.clock)
    val poller =
        NowcastPoller(
            sites = config.sites,
            client = NowcastClient(httpClient, config.metNoBaseUrl),
            states = states,
            clock = dependencies.clock,
            afterPoll = { site -> verdicts.verdictFor(site) }
        )
    // Locationforecast supplies only what the Nowcast lacks (cloud cover) and never feeds the Verdict.
    val forecasts = ForecastStates()
    val forecastPoller =
        LocationforecastPoller(
            sites = config.sites,
            client = LocationforecastClient(httpClient, config.metNoBaseUrl),
            states = forecasts,
            clock = dependencies.clock
        )
    val devices =
        Devices(
            sites = config.sites,
            verdicts = verdicts,
            states = states,
            forecasts = forecasts,
            clock = dependencies.clock
        )
    val transactions = ServerTransactions()

    configureSerialization()
    configureMonitoring(isReady = poller::allAttempted)
    configureManagementRouting(devices, transactions)
    configureAlpacaRouting(devices, transactions)
    configureSetupPages(config.sites, verdicts, states, forecasts, dependencies.clock)

    if (dependencies.startPolling) {
        poller.start(this)
        forecastPoller.start(this)
    }
    if (config.discovery.enabled) AlpacaDiscovery(config.discovery.port, config.alpacaPort).start(this)

    return Runtime(config.sites, poller, forecastPoller, states, verdicts)
}
