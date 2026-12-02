# alpaca-met-no

> **Status: under development.** This README describes the intended behaviour.

This provides:

- A rain safety monitor for [N.I.N.A.](https://nighttime-imaging.eu/) and [Polaris](https://polaris-astro.app.br/)
- Weather data for [N.I.N.A.](https://nighttime-imaging.eu/) and [Polaris](https://polaris-astro.app.br/)

`alpaca-met-no` is a small [ASCOM Alpaca](https://ascom-standards.org/About/Index.htm) server. It watches MET Norway's radar-based **Nowcast** and the normal **Locationforecast** for each place you image from.

It can tell N.I.N.A. or Polaris whether rain is on its way, so the sequence can park the mount and close the roof before the first drops arrive.

It covers **the Nordic area only**, because that is where MET Norway's Nowcast has radar coverage.

**Using it from N.I.N.A.?** See **[USAGE.md](USAGE.md)**: setting up a profile per Site, adding the weather, reading the safety Verdict, and troubleshooting.

**Using it from Polaris?** See **[USAGE.md](USAGE.md#polaris-safety-monitor)**: connecting the Safety Monitor and Weather cards, reading the values, and stopping a sequence when it turns Unsafe.

This README covers what the server is, and how to run and build it.

---

## How it decides

For each **Site** (a named place you set up at, such as _Home_, _Stables_ or _Summer cabin_), the server fetches the Nowcast every few minutes. The Nowcast gives the expected rain rate in 5-minute steps for the next two hours.

The Site is **Unsafe** when:

- any step within the **Look-ahead Window** (default 30 min) has a rain rate above the **threshold** (default anything above 0 mm/h), **or**
- the server cannot get a Nowcast it trusts: met.no is unreachable, radar coverage is reported temporarily unavailable, or the newest data is more than 15 minutes old. Missing data counts as Unsafe, never Safe.

The one exception is a Site **outside the radar area** (MET Norway reports _no coverage_). There, the Nowcast will never see rain, so the Site is **Safe** and its page says so. Rain can't make it Unsafe, so don't rely on the Safety Monitor at such a Site.

After being Unsafe, a Site only becomes **Safe** again when the Look-ahead Window has stayed dry for the whole **Dry Period** (default 15 min). This stops a passing shower from opening and closing the roof again and again.

When the server starts, it has no rain history, so it reports Safe straight away if the Look-ahead Window is dry. A redeploy therefore doesn't trigger safety actions on every rig.

The server keeps track of which clients are connected in memory only, so a restart disconnects every client. Polaris treats a Safety Monitor that is no longer connected as Unsafe and doesn't reconnect it by itself, so **a restart stops a running Polaris sequence** that uses the safety monitor, until someone presses Connect again ([USAGE.md](USAGE.md#9-troubleshooting)).

Every client connected to the same Site sees the same verdict and the same weather values.

## What N.I.N.A. or Polaris sees

Each Site appears as **two Alpaca devices that share one device number**:

| Device                  | Use in N.I.N.A.              | Use in Polaris                                                    | Provides                                                                                                                                                                         |
| ----------------------- | ---------------------------- | ----------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **SafetyMonitor**       | _Equipment → Safety Monitor_ | _RIGS → Safety Monitor_ card                                      | `IsSafe`: the Safe/Unsafe verdict above                                                                                                                                          |
| **ObservingConditions** | _Equipment → Weather_        | _RIGS → Weather_ card, driver _Alpaca (ASCOM)_                    | `RainRate` (mm/h), `Temperature`, `Humidity`, `DewPoint`, `WindSpeed`, `WindGust`, `WindDirection` from the Nowcast, falling back to the hourly Locationforecast. `CloudCover` (%) from the Locationforecast |

The Nowcast has no cloud cover, so `CloudCover` comes from MET Norway's hourly **Locationforecast**. The Locationforecast also fills in any other value the Nowcast can't give right now. For example, a Site outside the radar area gets its `RainRate` from the forecast for the current hour, and so does any Site while its Nowcast is stale. The Nowcast is always preferred when it has a value ([ADR-0003](docs/adr/0003-locationforecast-fills-observingconditions-gaps.md)). Locationforecast values are **information only and never affect Safe or Unsafe**: the Verdict uses the Nowcast alone, so a Locationforecast outage can't make a Site Unsafe, and its rain can't either.

The remaining values (pressure, sky brightness, sky quality, sky temperature, star FWHM) are reported as _not implemented_. The Locationforecast only has sea-level pressure, and ASCOM requires pressure at the observatory.

## Sites and device numbers

Alpaca gives a client no way to tell a server _where_ it is. A connection consists of only a host, a port and a **device number**. So each Site is defined in the server's config and given a fixed device number, and **the device number you connect to is the Site you're at**.

Using a portable rig at several places works well with N.I.N.A. profiles:

1. Create one profile per place (_Home_, _Stables_, …). You probably already do this, since the profile also holds the site latitude and longitude for the mount.
2. In each profile, point the Safety Monitor (and Weather, if you use it) at that place's device number.
3. When you move, switch profile. Nothing changes on the server.

Polaris saves the Safety Monitor and Weather devices on the **rig**, so a rig pins a Site the same way a N.I.N.A. profile does. To move, pick the other Site's devices on the rig's cards (or keep one rig per Site).

Device numbers are written explicitly in the config, not taken from their order in the list. Removing a Site therefore never shifts another Site onto a number an old profile still uses. Connecting to a device number that has no Site fails with an error, instead of quietly giving you somewhere else's weather.

To check which number is which, open `http://<server>:11111/setup` in a browser. It lists every Site with its device number, coordinates, current verdict and how fresh the Nowcast is.

## Running it

### Container

Images are published to the GitHub Container Registry for `amd64` and `arm64`, so they run on a Raspberry Pi in the observatory too.

```bash
docker run -d --name alpaca-met-no \
  -p 11111:11111 \
  -p 32227:32227/udp \
  -v "$PWD/alpaca-met-no.yaml:/config/alpaca-met-no.yaml:ro" \
  -e ALPACA_MET_CONFIG=/config/alpaca-met-no.yaml \
  ghcr.io/chrissearle/alpaca-met-no:latest
```

- **11111/tcp**: the Alpaca API and setup pages (the conventional Alpaca port).
- **32227/udp**: Alpaca discovery, so clients can find the server by themselves. The server answers a discovery broadcast with the port of its Alpaca API (11111, or whatever `PORT` sets).

Discovery is a LAN broadcast, so it only works when the server sees the LAN's broadcasts directly: on the host itself or with host networking (`--network host`), not behind Docker's default bridge network. If N.I.N.A. can't find the server, add it by host and port instead (see below). Polaris's Safety Monitor and Weather cards only list devices that **Alpaca Discover** found, so to set them up in Polaris discovery has to reach the server (see [USAGE.md](USAGE.md#polaris-safety-monitor)). On macOS, allow Java to accept incoming connections when the firewall asks.

### Configuration

Your settings go in one YAML file, named by the `ALPACA_MET_CONFIG` environment variable. It is merged over the server's built-in configuration, so it only needs what's yours. [`config/example.yaml`](config/example.yaml) is a complete starting point:

```yaml
metno:
  # Required by MET Norway's terms of service: identify the app and give a way to contact you.
  userAgent: "alpaca-met-no/1.0 you@example.com"

alpaca:
  discovery:
    enabled: true # set false when running in Kubernetes (see below)

safety: # defaults for every Site (these are the built-in values)
  lookAheadMinutes: 30
  rainThresholdMmPerHour: 0.0 # Unsafe when the rain rate is ABOVE this
  dryPeriodMinutes: 15
  staleAfterMinutes: 15

sites:
  - deviceNumber: 0
    name: Home
    latitude: 59.9139
    longitude: 10.7522
  - deviceNumber: 1
    name: Mountain cabin
    latitude: 61.1153
    longitude: 10.4662
    lookAheadMinutes: 45 # any safety setting can be overridden per Site
```

Notes:

- Coordinates are rounded to 4 decimal places (about 10 m) before they are sent to met.no, as MET Norway's terms require.
- `safety` can be left out entirely; the values shown are the defaults.
- `metno.baseUrl` (default `https://api.met.no`) only needs changing to point the server at a stub, as CI does.
- The server listens on port 11111. Set the `PORT` environment variable to change it.
- The server refuses to start if the config is invalid: no Sites, a missing User-Agent, two Sites sharing a device number, a negative device number, a blank name, or a coordinate out of range. It lists every problem at once.
- A Site outside the Nowcast area isn't rejected at startup, because only met.no can tell. That Site simply reports Unsafe, and the setup page shows why.

### Kubernetes

UDP broadcast discovery normally can't reach a pod, so set `alpaca.discovery.enabled: false` and add the device in N.I.N.A. by host and port. (`alpaca.discovery.port`, default 32227, changes the discovery port, but Alpaca clients always probe 32227.)

Health endpoints for probes:

| Endpoint        | Meaning                                                        |
| --------------- | -------------------------------------------------------------- |
| `/health/live`  | The process is up                                              |
| `/health/ready` | Config is loaded and the first Nowcast poll has been attempted |
| `/version`      | The build version                                              |

Readiness deliberately does **not** depend on met.no being reachable. If met.no is down, the server should stay up and report Unsafe. It should not drop out of the cluster and leave clients with nothing to talk to.

To add tracing, attach an OpenTelemetry Java agent through `JAVA_OPTS`. None is bundled.

## Adding it in N.I.N.A.

1. Open _Equipment → Safety Monitor_.
2. If discovery is on, refresh the device list and pick **alpaca-met-no – \<Site name\>**.
   If discovery is off, add an Alpaca device by hand with the server's host, port `11111` and the Site's device number.
3. Connect. Do the same under _Equipment → Weather_ if you want the rain rate and other values.

The device's settings button opens the setup page for that Site.

## Adding it to Polaris

[Polaris](https://polaris-astro.app.br/) (v0.98.292 or later) connects the **SafetyMonitor** on the RIGS tab's _Safety Monitor_ card and the **ObservingConditions** device on its _Weather_ card, both picked from the devices **Alpaca Discover** found. Its Safety trigger and _Loop While Safe_ then stop a sequence when the Site turns Unsafe. See [USAGE.md](USAGE.md#polaris-safety-monitor).

## Security

Alpaca has no authentication, and neither does this server. Anyone who can reach it can read your Sites' names and coordinates. **Run it only on a trusted network**: your LAN, or a VPN back to it from the cabin.

## Building from source

Requires JDK 25.

```bash
./gradlew check        # tests, detekt and kotlinter
./gradlew installDist  # build/install/alpaca-met-no/bin/alpaca-met-no

ALPACA_MET_CONFIG=config/example.yaml ./gradlew run   # run locally with the example Sites
```

The tests replay recorded Nowcast responses, so they never call met.no.

### Checking Alpaca compliance with ConformU

[ConformU](https://github.com/ASCOMInitiative/ConformU) is ASCOM's cross-platform conformance checker for Windows, macOS and Linux. It tells you whether a device behaves the way Alpaca clients such as N.I.N.A. expect. CI runs it automatically (see below). To check by hand, for example with your own config or a real Nowcast:

1. Start the server with a config containing at least one Site (`./gradlew run`, or the container).
2. Open ConformU and choose the device. Either let it discover the server, or enter the host, port `11111`, device type and the Site's device number by hand.
3. Run the conformance check for **SafetyMonitor**, then again for **ObservingConditions**, on the same device number.
4. Fix any errors it reports. Issues and information messages are worth reading too. For example, ObservingConditions properties the Nowcast doesn't provide are _expected_ to be reported as not implemented.

CI runs the same checks on every push. It runs `alpacaprotocol` and `conformance` for each device type against a server whose met.no requests go to a local stub, so results don't depend on the weather. The results appear in the GitHub Actions **job summary**, with errors and issues also shown as **annotations** on the run and on pull requests.

ConformU also has a command-line mode for running it yourself without a GUI:

```bash
conformu alpacaprotocol http://localhost:11111/api/v1/safetymonitor/0 -n protocol.log -r protocol.json
conformu conformance    http://localhost:11111/api/v1/safetymonitor/0 -n conformance.log -r conformance.json
```

It exits non-zero when it finds errors or issues. `-r` writes a machine-readable JSON results file. On Linux, ConformU needs the ICU library (`libicu`, already present on most desktop distributions). Without it, it stops immediately with a "Couldn't find a valid ICU package" error.

## Credits

- **Weather data from [MET Norway](https://www.met.no/)** via [api.met.no](https://api.met.no/), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The Nowcast product is built on the Nordic weather radar network; cloud cover comes from the Locationforecast.
- **[ASCOM Alpaca](https://ascom-standards.org/)**: the open device protocol this server implements.
- **[N.I.N.A.](https://nighttime-imaging.eu/)** (Nighttime Imaging 'N' Astronomy): the imaging suite this was built for.

This project is **not affiliated with or endorsed by MET Norway, the ASCOM Initiative or the N.I.N.A. project.**

## Licence

[MIT](LICENSE.md)
