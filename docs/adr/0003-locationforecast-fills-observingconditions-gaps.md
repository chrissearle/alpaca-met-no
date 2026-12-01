# The Locationforecast fills gaps in ObservingConditions, never the Verdict

ObservingConditions reads each value from the Nowcast when the Nowcast has it. When it doesn't, because the Site has no Radar Coverage (no rain rate), radar is temporarily unavailable, or the Nowcast is missing or stale, the value comes from the hourly Locationforecast step covering now. Cloud cover always comes from the Locationforecast, and wind gust only from the Nowcast, since each product has only one of them. Dew point is calculated from the temperature and humidity of one product, never one from each. `TimeSinceLastUpdate` for a sensor gives the age of the product its current value came from. If neither product has a value, it is an error giving both reasons. Nothing is made up.

This replaces the earlier rule that the Locationforecast only supplies values the Nowcast never has. That rule left a Site with no Radar Coverage without a rain rate at all.

The Verdict is unchanged. It uses the Nowcast alone. A weather model's hourly guess is not reliable enough to say it is safe to open up, and a Locationforecast outage must not make a Site Unsafe. A Site with no Radar Coverage stays Safe whatever the Locationforecast says (ADR-0002), and a temporary radar outage stays Unsafe (Fail Closed), even though ObservingConditions now shows a modelled rain rate in both cases.

## Considered Options

- **Locationforecast only for values the Nowcast never has**: the previous rule. Simple, but a Site outside the radar gets no rain rate, and any Nowcast outage blanks every value.
- **Fall back only with no Radar Coverage**: narrower, but a stale Nowcast would still blank values the Locationforecast has.
- **Pressure from the Locationforecast**: still not done. It only has sea-level pressure, and ASCOM wants pressure at the observatory.
