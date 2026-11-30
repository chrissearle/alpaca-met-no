# A Site with no Radar Coverage is Safe

Fail Closed makes any missing, stale or untrustworthy Nowcast Unsafe. Nowcast reports Radar Coverage as `ok`, `temporarily unavailable` or `no coverage`. `temporarily unavailable` is an outage and stays Unsafe. `no coverage` means the Site is outside the radar area for good: the Nowcast has no precipitation rate there and never will. Treating that as Unsafe would make the Site permanently Unsafe, so nobody could ever image there. A Site with no Radar Coverage is therefore Safe. Its reason says the Nowcast cannot see rain at the Site, so anyone reading the Site's page knows the Verdict there says nothing about rain. The other Fail Closed checks (no Nowcast, stale Nowcast) still apply.

## Considered Options

- **Keep it Unsafe**: consistent with Fail Closed, but makes the Site useless.
- **Refuse to configure such a Site**: coverage is only known after a poll, and the weather values are still useful there.
