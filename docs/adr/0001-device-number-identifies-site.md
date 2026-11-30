# A Device Number identifies a Site

The Alpaca protocol gives a N.I.N.A. Install no way to tell the server where it is: the client builds every URL as `/api/v1/{deviceType}/{deviceNumber}/{member}` from only scheme, host, port and Device Number, and neither SafetyMonitor nor ObservingConditions has a location property. So each Site is a fixed, named place in server-side configuration with an explicit Device Number (Home is 0), and a rig selects its Site by pointing that place's N.I.N.A. profile at the matching Device Number. Device Numbers are written explicitly per Site and never derived from list position, so removing a Site never silently re-targets an existing profile at a different place.

## Considered Options

- **Path or query parameters carrying coordinates**: impossible; N.I.N.A. offers no base-path or extra-parameter field.
- **Coordinates encoded in the Device Number**: fits in an int32 for the Nordic area, but unreadable and error-prone.
- **Site chosen by `Host` header with wildcard DNS**: works, but needs DNS changes per Site and gains nothing over the Device Number.
- **A single device whose active Site is switched on a setup page**: forgetting to switch yields a confident Safe for the wrong place — the worst failure this system can have.
- **Sites created and edited through a web UI**: rejected in favour of a config file; Sites change rarely and the server stays stateless.
- **A N.I.N.A. plugin pushing profile coordinates via a custom Alpaca `Action`**: fully automatic, but a separate C# project; remains possible later.
