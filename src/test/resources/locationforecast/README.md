# Locationforecast fixtures

`overcast.json` is a real MET Norway Locationforecast 2.0 "compact" response for 59.9139, 10.7522, recorded 2026-11-30 (`updated_at` 13:28:50 UTC). It is trimmed to its first 12 hourly steps, 13:00 to 00:00 UTC, all 100 % cloud.

`clearing.json` is an edited copy with `cloud_area_fraction` 40 % at 14:00 and 5 % at 15:00, so tests can see the step boundary.

`rain-now.json` is an edited copy with `precipitation_amount` 0.7 mm in the 13:00 step's `next_1_hours`, so tests can tell a RainRate taken from the Locationforecast from the Nowcast's 0.0.

The 13:00 step's other values differ from the Nowcast's first step (humidity 97.1 % against 98.7 %, wind 0.6 m/s from 309° against 0.5 m/s from 234.7°), so tests can see which product a value came from.

Tests set the clock to 2026-11-30T13:52:00Z, inside the 13:00 step.

Weather data from MET Norway (api.met.no), CC BY 4.0.
