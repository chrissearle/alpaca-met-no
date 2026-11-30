package net.chrissearle.alpacamet

import arrow.core.getOrElse
import io.ktor.server.application.Application
import io.ktor.server.cio.EngineMain
import net.chrissearle.alpacamet.alpaca.Devices
import net.chrissearle.alpacamet.alpaca.ServerTransactions
import net.chrissearle.alpacamet.alpaca.configureAlpacaRouting
import net.chrissearle.alpacamet.alpaca.configureManagementRouting
import net.chrissearle.alpacamet.config.InvalidConfiguration
import net.chrissearle.alpacamet.config.toAppConfig
import net.chrissearle.alpacamet.safety.NoNowcastVerdicts
import java.time.Clock

/** Environment variable naming the user's config file (Sites, met.no User-Agent, safety settings). */
const val CONFIG_ENV = "ALPACA_MET_CONFIG"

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

fun Application.module() {
    val config = environment.config.toAppConfig().getOrElse { throw InvalidConfiguration(it) }

    val devices = Devices(sites = config.sites, verdicts = NoNowcastVerdicts, clock = Clock.systemUTC())
    val transactions = ServerTransactions()

    configureSerialization()
    configureMonitoring()
    configureManagementRouting(devices, transactions)
    configureAlpacaRouting(devices, transactions)
}
