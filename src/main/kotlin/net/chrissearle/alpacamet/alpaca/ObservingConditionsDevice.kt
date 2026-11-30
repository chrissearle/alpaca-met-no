package net.chrissearle.alpacamet.alpaca

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import arrow.core.right
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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

/** Dew point in °C from air temperature (°C) and relative humidity (%), by the Magnus formula (Alduchov & Eskridge). */
fun dewPoint(
    temperature: Double,
    relativeHumidity: Double
): Double {
    val gamma = ln(relativeHumidity / PERCENT) + MAGNUS_A * temperature / (MAGNUS_B + temperature)
    return MAGNUS_B * gamma / (MAGNUS_A - gamma)
}

/** The sensors MET Norway's Nowcast can provide, by their ASCOM names; every other sensor is NotImplemented. */
private enum class Sensor(
    val ascomName: String,
    val read: (Readings) -> Double?
) {
    RainRate("RainRate", { it.rainRate }),
    Temperature("Temperature", { it.current.airTemperature }),
    Humidity("Humidity", { it.current.relativeHumidity }),
    DewPoint("DewPoint", { r ->
        r.current.airTemperature?.let { t -> r.current.relativeHumidity?.let { h -> dewPoint(t, h) } }
    }),
    WindSpeed("WindSpeed", { it.current.windSpeed }),
    WindGust("WindGust", { it.current.windSpeedOfGust }),
    WindDirection("WindDirection", { it.current.windFromDirection });

    val member: String = ascomName.lowercase()

    companion object {
        fun byName(name: String) = entries.firstOrNull { it.ascomName.equals(name, ignoreCase = true) }
    }
}

private val NOT_PROVIDED =
    listOf("CloudCover", "Pressure", "SkyBrightness", "SkyQuality", "SkyTemperature", "StarFWHM")

/**
 * What the current Nowcast says now. Temperature, humidity and wind come from the first step, the only one where
 * MET Norway provides them; the rain rate comes from the step covering now, and is only trusted with Radar Coverage.
 */
private data class Readings(
    val nowcast: Nowcast,
    val current: NowcastStep,
    val rainRate: Double?
)

class ObservingConditionsDevice(
    site: Site,
    connections: Connections,
    private val states: SiteStates,
    private val clock: Clock
) : AlpacaDevice(DeviceType.ObservingConditions, site, connections) {
    override val description: String
        get() = "Weather at ${site.name} from the MET Norway radar Nowcast. $CREDIT."

    override fun typeGet(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult? {
        val sensor = Sensor.entries.firstOrNull { it.member == member }
        return when {
            sensor != null -> requireConnected(parameters, member) { read(sensor) }
            member in NOT_PROVIDED.map { it.lowercase() } -> notImplemented(member).left()
            member == "averageperiod" -> requireConnected(parameters, member) { JsonPrimitive(0.0).right() }
            member == "timesincelastupdate" -> requireConnected(parameters, member) { timeSinceLastUpdate(parameters) }
            member == "sensordescription" -> requireConnected(parameters, member) { sensorDescription(parameters) }
            member == "devicestate" -> requireConnected(parameters, member) { deviceState() }
            else -> null
        }
    }

    override fun typePut(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult? =
        when (member) {
            "averageperiod" -> requireConnected(parameters, member) { setAveragePeriod(parameters) }
            "refresh" -> requireConnected(parameters, member) { null.right() }
            else -> null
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

    private fun read(sensor: Sensor): MemberResult =
        readings().flatMapValue { readings ->
            sensor.read(readings)?.let { JsonPrimitive(it).right() }
                ?: invalidOperation(
                    if (sensor == Sensor.RainRate) {
                        "Radar Coverage is '${readings.nowcast.radarCoverage.value}'"
                    } else {
                        "${sensor.ascomName} is not in the current Nowcast"
                    }
                ).left()
        }

    /**
     * Seconds since MET Norway updated the Nowcast. An empty sensor name means "any sensor";
     * a sensor we don't provide is NotImplemented.
     */
    private fun timeSinceLastUpdate(parameters: AlpacaParameters): MemberResult =
        sensorName(parameters).flatMap { name ->
            if (name.isNotEmpty() && Sensor.byName(name) == null) {
                notImplemented("TimeSinceLastUpdate($name)").left()
            } else {
                readings().flatMapValue { readings ->
                    val age = Duration.between(readings.nowcast.updatedAt, Instant.now(clock))
                    JsonPrimitive(age.toMillis() / MILLIS).right()
                }
            }
        }

    private fun sensorDescription(parameters: AlpacaParameters): MemberResult =
        sensorName(parameters).flatMap { name ->
            val sensor = Sensor.byName(name)
            when {
                sensor == null -> notImplemented("SensorDescription($name)").left()
                else -> "MET Norway Nowcast ${sensor.ascomName} for ${site.name}. $CREDIT".json().right()
            }
        }

    /** The sensor name parameter: empty means "any sensor"; an unknown name is InvalidValue. */
    private fun sensorName(parameters: AlpacaParameters): Either<AlpacaFailure, String> {
        val name = parameters["SensorName"]?.trim().orEmpty()
        val known =
            name.isEmpty() || Sensor.byName(name) != null || NOT_PROVIDED.any { it.equals(name, ignoreCase = true) }
        return if (known) name.right() else invalidValue("Unknown sensor '$name'").left()
    }

    private fun setAveragePeriod(parameters: AlpacaParameters): MemberResult {
        val period = parameters["AveragePeriod"]?.trim()?.toDoubleOrNull()
        return when {
            period == null -> AlpacaFailure.BadRequest("AveragePeriod must be a number").left()
            period == 0.0 -> null.right()
            else -> invalidValue("Only an AveragePeriod of 0 (instantaneous values) is supported").left()
        }
    }

    private fun deviceState(): MemberResult {
        val values = readings().getOrNull()
        val sensorStates =
            values
                ?.let { readings ->
                    Sensor.entries.mapNotNull { sensor ->
                        sensor.read(readings)?.let { sensor.ascomName to JsonPrimitive(it) }
                    }
                }.orEmpty()
        val timeStamp = "TimeStamp" to JsonPrimitive(Instant.now(clock).toString())

        return JsonArray(
            (sensorStates + timeStamp).map { (name, value) ->
                buildJsonObject {
                    put("Name", name)
                    put("Value", value)
                }
            }
        ).right()
    }

    private companion object {
        const val MILLIS = 1000.0
    }
}

private fun invalidOperation(message: String) = AlpacaFailure.DeviceError(AlpacaErrorNumber.InvalidOperation, message)

private fun invalidValue(message: String) = AlpacaFailure.DeviceError(AlpacaErrorNumber.InvalidValue, message)

private fun <A> Either<AlpacaFailure.DeviceError, A>.flatMapValue(f: (A) -> MemberResult): MemberResult =
    fold({ it.left() }, f)
