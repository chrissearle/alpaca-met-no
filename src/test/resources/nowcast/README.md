# Nowcast fixtures

`dry.json` is a real MET Norway Nowcast 2.0 "complete" response for 59.9139, 10.7522, recorded 2026-11-30 at 13:48 UTC. It has 23 steps at 5-minute intervals from 13:50 to 15:40 UTC, with no rain anywhere.

The other files are edited copies, used to make each scenario happen:

| File | Edit |
|---|---|
| `rain-in-window.json` | 1.2 mm/h at 14:10 |
| `rain-beyond-window.json` | 0.8 mm/h at 14:30 (outside a 30 min Look-ahead Window from 13:52, inside a 45 min one) |
| `rain-at-threshold.json` | 0.5 mm/h at 14:00 |
| `radar-unavailable.json` | `radar_coverage` set to `temporarily unavailable` |
| `malformed.json` | truncated after 500 characters |
| `no-coverage.json` | the shape MET Norway sends for a location with no radar at all: `radar_coverage` set to `no coverage`, only the first step, and no `precipitation_rate` in it |

Tests set the clock to 2026-11-30T13:52:00Z.

Weather data from MET Norway (api.met.no), CC BY 4.0.
