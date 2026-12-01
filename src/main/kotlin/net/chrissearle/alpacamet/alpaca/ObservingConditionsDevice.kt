package net.chrissearle.alpacamet.alpaca

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.chrissearle.alpacamet.forecast.ForecastStates
import net.chrissearle.alpacamet.nowcast.SiteStates
import net.chrissearle.alpacamet.site.Site
import java.time.Clock
import java.time.Duration
import java.time.Instant

private val NOT_PROVIDED =
    listOf("Pressure", "SkyBrightness", "SkyQuality", "SkyTemperature", "StarFWHM")

class ObservingConditionsDevice(
    site: Site,
    connections: Connections,
    states: SiteStates,
    forecasts: ForecastStates,
    private val clock: Clock
) : AlpacaDevice(DeviceType.ObservingConditions, site, connections) {
    private val weather = SiteWeather(site, states, forecasts, clock)

    override val description: String
        get() =
            "Weather at ${site.name} from the MET Norway radar Nowcast, with cloud cover - and anything the Nowcast " +
                "can't give right now - from the Location Forecast. $CREDIT."

    override fun typeGet(
        member: String,
        parameters: AlpacaParameters
    ): MemberResult? {
        val sensor = Sensor.entries.firstOrNull { it.member == member }
        return when {
            sensor != null -> {
                requireConnected(
                    parameters,
                    member
                ) { weather.read(sensor).flatMapValue { JsonPrimitive(it.value).right() } }
            }

            member in NOT_PROVIDED.map { it.lowercase() } -> {
                notImplemented(member).left()
            }

            member == "averageperiod" -> {
                requireConnected(parameters, member) { JsonPrimitive(0.0).right() }
            }

            member == "timesincelastupdate" -> {
                requireConnected(parameters, member) { timeSinceLastUpdate(parameters) }
            }

            member == "sensordescription" -> {
                requireConnected(parameters, member) { sensorDescription(parameters) }
            }

            member == "devicestate" -> {
                requireConnected(parameters, member) { deviceState() }
            }

            else -> {
                null
            }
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

    /**
     * Seconds since MET Norway updated the product a sensor's current value came from. An empty sensor name means
     * "any sensor": the most recently updated product. A sensor we don't provide is NotImplemented.
     */
    private fun timeSinceLastUpdate(parameters: AlpacaParameters): MemberResult =
        sensorName(parameters).flatMap { name ->
            val sensor = Sensor.byName(name)
            val updated =
                when {
                    name.isEmpty() -> {
                        weather.lastUpdatedAt()
                    }

                    sensor != null -> {
                        weather.read(sensor).map { it.updatedAt }
                    }

                    else -> {
                        return@flatMap notImplemented("TimeSinceLastUpdate($name)").left()
                    }
                }
            updated.flatMapValue { JsonPrimitive(Duration.between(it, Instant.now(clock)).toMillis() / MILLIS).right() }
        }

    private fun sensorDescription(parameters: AlpacaParameters): MemberResult =
        sensorName(parameters).flatMap { name ->
            val sensor = Sensor.byName(name)
            when {
                sensor == null -> {
                    notImplemented("SensorDescription($name)").left()
                }

                sensor.nowcast == null -> {
                    "MET Norway Location Forecast ${sensor.ascomName} for ${site.name}, hourly. $CREDIT".json().right()
                }

                sensor.forecast == null -> {
                    "MET Norway Nowcast ${sensor.ascomName} for ${site.name}. $CREDIT".json().right()
                }

                else -> {
                    (
                        "MET Norway Nowcast ${sensor.ascomName} for ${site.name}, or the hourly Location Forecast's " +
                            "when the Nowcast can't give it. $CREDIT"
                    ).json().right()
                }
            }
        }

    /** The sensor name parameter: empty means "any sensor"; an unknown name is InvalidValue. */
    private fun sensorName(parameters: AlpacaParameters): Either<AlpacaFailure, String> {
        val name = parameters["SensorName"]?.trim().orEmpty()
        val known =
            name.isEmpty() ||
                Sensor.byName(name) != null ||
                NOT_PROVIDED.any { it.equals(name, ignoreCase = true) }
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
        val sensorStates =
            Sensor.entries.mapNotNull { sensor ->
                weather.read(sensor).getOrNull()?.let { sensor.ascomName to JsonPrimitive(it.value) }
            }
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

private fun invalidValue(message: String) = AlpacaFailure.DeviceError(AlpacaErrorNumber.InvalidValue, message)

private fun <A> Either<AlpacaFailure.DeviceError, A>.flatMapValue(f: (A) -> MemberResult): MemberResult =
    fold({ it.left() }, f)
