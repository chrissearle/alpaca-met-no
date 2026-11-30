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
 * One 5-minute Nowcast step. With Radar Coverage, the precipitation rate is present in every step; MET Norway
 * gives the other values for the first (current) step only. With no radar coverage at all, MET Norway sends a
 * single step with no precipitation rate.
 */
data class NowcastStep(
    val time: Instant,
    val precipitationRate: Double? = null,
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
