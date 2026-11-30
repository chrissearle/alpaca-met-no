package net.chrissearle.alpacamet.nowcast

import java.time.Instant

/** Nowcast's own statement of whether radar data is currently available for a location. */
@JvmInline
value class RadarCoverage(
    val value: String
) {
    val isOk: Boolean get() = value == "ok"
}

/**
 * One 5-minute Nowcast step. Only the precipitation rate is present in every step; MET Norway gives the
 * other values for the first (current) step only.
 */
data class NowcastStep(
    val time: Instant,
    val precipitationRate: Double,
    val airTemperature: Double? = null,
    val relativeHumidity: Double? = null,
    val windSpeed: Double? = null,
    val windSpeedOfGust: Double? = null,
    val windFromDirection: Double? = null
)

/** MET Norway's radar-based short-term precipitation forecast for one Site. */
data class Nowcast(
    val updatedAt: Instant,
    val radarCoverage: RadarCoverage,
    val steps: List<NowcastStep>
)
