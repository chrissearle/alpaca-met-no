package net.chrissearle.alpacamet.alpaca

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import arrow.core.right
import net.chrissearle.alpacamet.forecast.ForecastStates
import net.chrissearle.alpacamet.forecast.ForecastStep
import net.chrissearle.alpacamet.forecast.Locationforecast
import net.chrissearle.alpacamet.nowcast.Nowcast
import net.chrissearle.alpacamet.nowcast.NowcastStep
import net.chrissearle.alpacamet.nowcast.SiteStates
import net.chrissearle.alpacamet.site.Site
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.math.ln

private const val MAGNUS_A = 17.625
private const val MAGNUS_B = 243.04
private const val PERCENT = 100.0
private val STEP_LENGTH: Duration = Duration.ofMinutes(5)

/** The model updates about hourly, so two hours tolerates one missed update. Fixed by design, not a setting. */
private val FORECAST_STALE_AFTER: Duration = Duration.ofHours(2)

/** Dew point in °C from air temperature (°C) and relative humidity (%), by the Magnus formula (Alduchov & Eskridge). */
fun dewPoint(
    temperature: Double,
    relativeHumidity: Double
): Double {
    val gamma = ln(relativeHumidity / PERCENT) + MAGNUS_A * temperature / (MAGNUS_B + temperature)
    return MAGNUS_B * gamma / (MAGNUS_A - gamma)
}

/** Dew point from one product's temperature and humidity; never mixes products. */
private fun dewPointOf(
    temperature: Double?,
    relativeHumidity: Double?
): Double? = temperature?.let { t -> relativeHumidity?.let { h -> dewPoint(t, h) } }

/**
 * The ObservingConditions sensors we provide, by their ASCOM names, and how to read each from the two MET Norway
 * products. A null reader means that product never has the value. Every other sensor is NotImplemented.
 */
internal enum class Sensor(
    val ascomName: String,
    val label: String,
    val unit: String,
    val nowcast: ((Readings) -> Double?)?,
    val forecast: ((ForecastStep) -> Double?)?
) {
    RainRate("RainRate", "Rain rate", "mm/h", { it.rainRate }, { it.precipitationAmount }),
    Temperature("Temperature", "Temperature", "°C", { it.current.airTemperature }, { it.airTemperature }),
    Humidity("Humidity", "Humidity", "%", { it.current.relativeHumidity }, { it.relativeHumidity }),
    DewPoint(
        "DewPoint",
        "Dew point",
        "°C",
        { dewPointOf(it.current.airTemperature, it.current.relativeHumidity) },
        { dewPointOf(it.airTemperature, it.relativeHumidity) }
    ),
    WindSpeed("WindSpeed", "Wind speed", "m/s", { it.current.windSpeed }, { it.windSpeed }),
    WindGust("WindGust", "Wind gust", "m/s", { it.current.windSpeedOfGust }, null),
    WindDirection("WindDirection", "Wind direction", "°", { it.current.windFromDirection }, { it.windFromDirection }),
    CloudCover("CloudCover", "Cloud cover", "%", null, { it.cloudAreaFraction });

    val member: String = ascomName.lowercase()

    companion object {
        fun byName(name: String) = entries.firstOrNull { it.ascomName.equals(name, ignoreCase = true) }
    }
}

/**
 * What the current Nowcast says now. Temperature, humidity and wind come from the first step, the only one where
 * MET Norway provides them; the rain rate comes from the step covering now, and is only trusted with Radar Coverage.
 */
internal data class Readings(
    val nowcast: Nowcast,
    val current: NowcastStep,
    val rainRate: Double?
)

/** The MET Norway product a value came from, by the name people see. */
internal enum class Product(
    val displayName: String
) {
    Nowcast("Nowcast"),
    Locationforecast("Location Forecast")
}

/** One sensor value, the product it came from, and when MET Norway updated that product. */
internal data class Reading(
    val value: Double,
    val updatedAt: Instant,
    val product: Product
)

/**
 * A Site's current weather values for ObservingConditions, from both MET Norway products. The Nowcast is preferred;
 * the Locationforecast fills in whatever the Nowcast can't give right now (see ADR-0003). Never used for the Verdict.
 */
internal class SiteWeather(
    private val site: Site,
    private val states: SiteStates,
    private val forecasts: ForecastStates,
    private val clock: Clock
) {
    /**
     * The sensor's value from the Nowcast if it has one, otherwise from the Locationforecast. When neither has it,
     * the error gives each product's reason; a value is never made up.
     */
    fun read(sensor: Sensor): Either<AlpacaFailure.DeviceError, Reading> {
        val attempts =
            listOfNotNull(
                sensor.nowcast?.let { fromNowcast(sensor, it) },
                sensor.forecast?.let { fromForecast(sensor, it) }
            )
        return attempts.firstOrNull { it.isRight() }
            ?: invalidOperation(attempts.mapNotNull { it.leftOrNull()?.message }.joinToString("; ")).left()
    }

    /** When the most recently updated usable product was updated. */
    fun lastUpdatedAt(): Either<AlpacaFailure.DeviceError, Instant> {
        val nowcastUpdated = readings().map { it.nowcast.updatedAt }
        val forecastUpdated = forecast().map { it.updatedAt }
        return listOfNotNull(nowcastUpdated.getOrNull(), forecastUpdated.getOrNull()).maxOrNull()?.right()
            ?: nowcastUpdated
    }

    private fun readings(): Either<AlpacaFailure.DeviceError, Readings> =
        either {
            val state = states[site.deviceNumber]
            val now = Instant.now(clock)
            val nowcast = ensureNotNull(state.nowcast) { invalidOperation("No Nowcast received yet") }
            val lastSuccessAt = ensureNotNull(state.lastSuccessAt) { invalidOperation("No Nowcast received yet") }
            ensure(Duration.between(lastSuccessAt, now) <= Duration.ofMinutes(site.safety.staleAfterMinutes.toLong())) {
                invalidOperation("Nowcast is stale: last successful poll at $lastSuccessAt")
            }

            val rainStep = nowcast.steps.firstOrNull { it.time <= now && now < it.time.plus(STEP_LENGTH) }
            Readings(
                nowcast = nowcast,
                current = nowcast.steps.first(),
                rainRate = (rainStep ?: nowcast.steps.first()).precipitationRate.takeIf { nowcast.radarCoverage.isOk }
            )
        }

    /** A Locationforecast that is present and fresh enough to use. */
    private fun forecast(): Either<AlpacaFailure.DeviceError, Locationforecast> =
        either {
            val state = forecasts[site.deviceNumber]
            val forecast =
                ensureNotNull(state.forecast) {
                    invalidOperation("No Location Forecast received yet" + state.lastFailure?.let { ": $it" }.orEmpty())
                }
            val lastSuccessAt =
                ensureNotNull(state.lastSuccessAt) { invalidOperation("No Location Forecast received yet") }
            ensure(Duration.between(lastSuccessAt, Instant.now(clock)) <= FORECAST_STALE_AFTER) {
                invalidOperation("Location Forecast is stale: last successful poll at $lastSuccessAt")
            }
            forecast
        }

    private fun fromNowcast(
        sensor: Sensor,
        read: (Readings) -> Double?
    ): Either<AlpacaFailure.DeviceError, Reading> =
        readings().flatMap { readings ->
            read(readings)?.let { Reading(it, readings.nowcast.updatedAt, Product.Nowcast).right() }
                ?: invalidOperation(
                    if (sensor == Sensor.RainRate) {
                        "Radar Coverage is '${readings.nowcast.radarCoverage.value}'"
                    } else {
                        "${sensor.ascomName} is not in the current Nowcast"
                    }
                ).left()
        }

    private fun fromForecast(
        sensor: Sensor,
        read: (ForecastStep) -> Double?
    ): Either<AlpacaFailure.DeviceError, Reading> =
        forecast().flatMap { forecast ->
            either {
                val step =
                    ensureNotNull(
                        forecast.stepAt(Instant.now(clock))
                    ) { invalidOperation("The Location Forecast has no step covering now") }
                val value =
                    ensureNotNull(
                        read(step)
                    ) { invalidOperation("${sensor.ascomName} is not in the current Location Forecast step") }
                Reading(value, forecast.updatedAt, Product.Locationforecast)
            }
        }
}

internal fun invalidOperation(message: String) = AlpacaFailure.DeviceError(AlpacaErrorNumber.InvalidOperation, message)
