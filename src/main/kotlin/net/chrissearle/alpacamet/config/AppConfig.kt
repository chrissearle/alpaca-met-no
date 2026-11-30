package net.chrissearle.alpacamet.config

import arrow.core.Either
import arrow.core.EitherNel
import arrow.core.NonEmptyList
import arrow.core.flatMap
import arrow.core.left
import arrow.core.leftNel
import arrow.core.mapOrAccumulate
import arrow.core.right
import arrow.core.toEitherNel
import io.ktor.server.config.ApplicationConfig
import net.chrissearle.alpacamet.site.DeviceNumber
import net.chrissearle.alpacamet.site.Site
import net.chrissearle.alpacamet.site.Sites

data class SafetySettings(
    val lookAheadMinutes: Int = DEFAULT_LOOK_AHEAD_MINUTES,
    val rainThresholdMmPerHour: Double = DEFAULT_RAIN_THRESHOLD,
    val dryPeriodMinutes: Int = DEFAULT_DRY_PERIOD_MINUTES,
    val staleAfterMinutes: Int = DEFAULT_STALE_AFTER_MINUTES
) {
    companion object {
        const val DEFAULT_LOOK_AHEAD_MINUTES = 30
        const val DEFAULT_RAIN_THRESHOLD = 0.0
        const val DEFAULT_DRY_PERIOD_MINUTES = 15
        const val DEFAULT_STALE_AFTER_MINUTES = 15
    }
}

data class DiscoverySettings(
    val enabled: Boolean = true,
    val port: Int = DEFAULT_DISCOVERY_PORT
)

data class AppConfig(
    val userAgent: String,
    val metNoBaseUrl: String,
    val sites: Sites,
    /** The HTTP port the Alpaca API listens on - what discovery tells clients. */
    val alpacaPort: Int = DEFAULT_ALPACA_PORT,
    val discovery: DiscoverySettings = DiscoverySettings()
)

const val DEFAULT_ALPACA_PORT = 11111
const val DEFAULT_DISCOVERY_PORT = 32227

const val DEFAULT_MET_NO_BASE_URL = "https://api.met.no"

class InvalidConfiguration(
    errors: NonEmptyList<String>
) : IllegalStateException("Invalid configuration:\n" + errors.joinToString("\n") { " - $it" })

private const val MAX_LATITUDE = 90.0
private const val MAX_LONGITUDE = 180.0

/** Reads and validates the whole configuration, reporting every problem at once rather than only the first. */
fun ApplicationConfig.toAppConfig(): EitherNel<String, AppConfig> =
    safetySettings(label = "safety", fallback = SafetySettings()).flatMap { defaults ->
        Either.zipOrAccumulate(
            requiredString("metno.userAgent", "metno.userAgent").toEitherNel(),
            sites(defaults),
            optionalInt("ktor.deployment.port", "ktor.deployment.port", DEFAULT_ALPACA_PORT).toEitherNel(),
            discovery()
        ) { userAgent, sites, alpacaPort, discovery ->
            AppConfig(
                userAgent = userAgent,
                metNoBaseUrl = stringOrNull("metno.baseUrl") ?: DEFAULT_MET_NO_BASE_URL,
                sites = sites,
                alpacaPort = alpacaPort,
                discovery = discovery
            )
        }
    }

private fun ApplicationConfig.discovery(): EitherNel<String, DiscoverySettings> =
    Either.zipOrAccumulate(
        optionalBoolean("alpaca.discovery.enabled", "alpaca.discovery.enabled", default = true).toEitherNel(),
        optionalInt("alpaca.discovery.port", "alpaca.discovery.port", DEFAULT_DISCOVERY_PORT).toEitherNel()
    ) { enabled, port -> DiscoverySettings(enabled, port) }

private fun ApplicationConfig.sites(defaults: SafetySettings): EitherNel<String, Sites> {
    val entries = if (hasPath("sites")) configList("sites") else emptyList()

    if (entries.isEmpty()) return "at least one Site must be configured under sites".leftNel()

    return entries
        .withIndex()
        .mapOrAccumulate { (index, entry) -> entry.site("sites[$index]", defaults).bindNel() }
        .flatMap { sites ->
            val duplicates = sites.groupBy { it.deviceNumber }.filterValues { it.size > 1 }.keys
            if (duplicates.isEmpty()) {
                Sites(sites).right()
            } else {
                "duplicate deviceNumber: ${duplicates.joinToString()}".leftNel()
            }
        }
}

private fun ApplicationConfig.site(
    label: String,
    defaults: SafetySettings
): EitherNel<String, Site> =
    Either.zipOrAccumulate(
        requiredInt("deviceNumber", label)
            .flatMap { if (it >= 0) DeviceNumber(it).right() else "$label.deviceNumber must not be negative".left() }
            .toEitherNel(),
        requiredString("name", label).toEitherNel(),
        requiredDouble("latitude", label).within(-MAX_LATITUDE..MAX_LATITUDE, "$label.latitude").toEitherNel(),
        requiredDouble("longitude", label).within(-MAX_LONGITUDE..MAX_LONGITUDE, "$label.longitude").toEitherNel(),
        safetySettings(label = label, fallback = defaults, prefix = "")
    ) { deviceNumber, name, latitude, longitude, safety ->
        Site(deviceNumber, name, latitude, longitude, safety)
    }

/** Safety settings under [prefix] (or this node itself when blank); every value not given falls back to [fallback]. */
private fun ApplicationConfig.safetySettings(
    label: String,
    fallback: SafetySettings,
    prefix: String = "safety"
): EitherNel<String, SafetySettings> {
    fun key(name: String) = if (prefix.isBlank()) name else "$prefix.$name"

    return Either.zipOrAccumulate(
        optionalInt(
            key("lookAheadMinutes"),
            label,
            fallback.lookAheadMinutes
        ).positive("$label.lookAheadMinutes").toEitherNel(),
        optionalDouble(key("rainThresholdMmPerHour"), label, fallback.rainThresholdMmPerHour)
            .flatMap { if (it >= 0.0) it.right() else "$label.rainThresholdMmPerHour must not be negative".left() }
            .toEitherNel(),
        optionalInt(
            key("dryPeriodMinutes"),
            label,
            fallback.dryPeriodMinutes
        ).positive("$label.dryPeriodMinutes").toEitherNel(),
        optionalInt(
            key("staleAfterMinutes"),
            label,
            fallback.staleAfterMinutes
        ).positive("$label.staleAfterMinutes").toEitherNel()
    ) { lookAhead, threshold, dryPeriod, staleAfter ->
        SafetySettings(lookAhead, threshold, dryPeriod, staleAfter)
    }
}
