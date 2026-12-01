# Alpaca MET

An ASCOM Alpaca server that tells N.I.N.A. installs whether it is safe to image, based on MET Norway's radar nowcast of rain at their location in the Nordics.

## Language

### Protocol

**Alpaca Server**:
One running instance of this application, serving Alpaca devices over HTTP to any number of N.I.N.A. installs.
_Avoid_: Driver, service

**N.I.N.A. Install**:
One copy of N.I.N.A. controlling one imaging rig; the client of the Alpaca Server.
_Avoid_: Client, user, NINA

**SafetyMonitor**:
The Alpaca device type that answers a single question: is it safe to image right now.
_Avoid_: Safety device, rain sensor

**ObservingConditions**:
The Alpaca device type that reports measured or forecast weather values such as rain rate and temperature.
_Avoid_: Weather device, weather station

**Device Number**:
The integer in every Alpaca request that identifies which Site the N.I.N.A. Install is asking about; Home is 0.
_Avoid_: Device ID, index

### Place

**Site**:
A named, fixed place where a rig may be set up (e.g. Home, Stables, Summer cabin), identified by its Device Number and defined in the Alpaca Server's configuration.
_Avoid_: Location, rig, observatory, station

### Weather

**Nowcast**:
MET Norway's radar-based short-term precipitation forecast at 5-minute steps for the next two hours, covering the Nordic area only.
_Avoid_: Forecast, radar data

**Locationforecast**:
MET Norway's hourly weather-model forecast for any location. ObservingConditions takes cloud cover from it, and any other value the Nowcast can't give right now (see ADR-0003). Never used for the Verdict.
_Avoid_: Forecast, weather forecast

**Radar Coverage**:
Nowcast's own statement of whether radar data is currently available for a location: _ok_, _temporarily unavailable_, or _no coverage_ (outside the radar area for good).

### Safety

**Verdict**:
The Safe-or-Unsafe answer the Alpaca Server currently holds for a Site, shared by every N.I.N.A. Install connected to it.
_Avoid_: Status, state, alert level

**Unsafe**:
The verdict that rain is present or expected within the Look-ahead Window, or that no trustworthy Nowcast is available.
_Avoid_: Raining, alert

**Safe**:
The verdict that no rain is expected in the Look-ahead Window and the Dry Period has elapsed.

**Look-ahead Window**:
How far into the Nowcast the Alpaca Server looks for rain when deciding Safe or Unsafe.
_Avoid_: Horizon, lead time

**Dry Period**:
How long the Look-ahead Window must stay rain-free after being Unsafe before the verdict returns to Safe.
_Avoid_: Cooldown, hysteresis, re-safe delay

**Fail Closed**:
The rule that any missing, stale or untrustworthy Nowcast yields Unsafe. A Site with no Radar Coverage at all is the one exception: it is Safe, because the Nowcast will never see rain there (see ADR-0002).
