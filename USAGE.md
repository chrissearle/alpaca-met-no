# Using alpaca-met-no from N.I.N.A. or Polaris

This guide is for the imager at the telescope. It covers how to connect [N.I.N.A.](https://nighttime-imaging.eu/) or [Polaris](https://polaris-astro.app.br/) to alpaca-met-no, what the server's answers mean, and what to do when something looks wrong.

To install, configure or deploy the server, see the [README](README.md). This guide assumes a server is already running and that you know its address (for example `http://alpaca-server:11111`).

---

## What it tells you

alpaca-met-no watches MET Norway's radar **Nowcast** for each **Site** (a named place you image from, such as _Home_ or _Summer cabin_). The Nowcast estimates rain in 5-minute steps for the next two hours. From it, the server offers each Site as two devices:

- a **Safety Monitor**, which gives the Site's **Verdict**:
  - **Safe**: no rain is expected soon, and the data is fresh and trustworthy.
  - **Unsafe**: rain is on its way, rain was seen recently, or the server can't vouch for the data.
- a **Weather** device (ASCOM calls it _ObservingConditions_), which gives the current rain rate, temperature, humidity, dew point and wind from the same Nowcast, plus cloud cover. MET Norway's hourly Locationforecast fills in any of these the Nowcast can't give.

What each app can do with them:

|                     | N.I.N.A.                                                       | Polaris                                                                 |
| ------------------- | -------------------------------------------------------------- | ----------------------------------------------------------------------- |
| Safety Monitor      | Yes: shows Safe/Unsafe, and sequences can close up when Unsafe | Yes: the Safety Monitor card shows SAFE/UNSAFE, and sequences can stop  |
| Weather values      | Yes: on the Weather panel, and usable in sequences             | Yes: on the Weather card; its cloud and wind limits can stop a sequence |
| Remembers your Site | Yes, per N.I.N.A. profile                                      | Yes, per rig                                                            |
| Finding the server  | Discovery, or by host and port                                 | Discovery only (Alpaca Discover), the first time you choose the devices |

The Polaris column was checked against the Polaris source for v0.98.292 (December 2026), so it may have changed since.

It is a forecast from radar, not a rain sensor on your roof. It covers **the Nordic area only**.

---

## 1. Find your Site's Device Number

Every Site has a fixed **Device Number**, and that number is how your app tells the server where you are. Home is 0. The others are whatever the server's owner chose.

Open the server's Site list in a browser:

```
http://<server>:11111/setup
```

It shows each Site's Device Number, name, coordinates and current Verdict. Note the number for each place you image from.

> The numbers never change when Sites are added or removed, so a setup made once stays correct.

---

## 2. Choosing the Site in your app

Alpaca can't send your location to the server, so **the Device Number you connect to is the Site you're at**. The apps handle this differently.

### N.I.N.A.: one profile per Site

This fits the way N.I.N.A. already works with profiles. Make one profile per place:

| N.I.N.A. profile | Profile location            | Safety Monitor                          | Weather         |
| ---------------- | --------------------------- | --------------------------------------- | --------------- |
| Home             | Home's latitude/longitude   | alpaca-met-no Home (Device Number 0)    | Device Number 0 |
| Stables          | Stables' latitude/longitude | alpaca-met-no Stables (Device Number 1) | Device Number 1 |
| Summer cabin     | …                           | Device Number 2                         | Device Number 2 |

Each profile already holds that place's latitude and longitude for the mount. Pointing the same profile at the matching Device Number means the mount and the rain warning always agree on where you are.

### Polaris: one rig per Site

Polaris saves the Safety Monitor and the Weather device on the **rig**, and connects them again when it starts. The rig therefore remembers the Site, like a N.I.N.A. profile. Choose the devices whose Device Number is that Site's ([step 3](#polaris-safety-monitor)). If you use one rig at several places, pick the new Site's devices on its cards when you move ([step 5](#5-moving-the-rig-to-another-site)).

---

## 3. Connecting

### N.I.N.A.: Safety Monitor

In the profile for a Site, open **Equipment → Safety Monitor**.

**If the server is on your local network and discovery is on**, N.I.N.A. finds it by itself. Refresh the device list and choose **alpaca-met-no \<Site name\>** for this profile's Site. The Site name is part of the device name, so you don't need to remember numbers.

**If N.I.N.A. doesn't list it** (common when the server runs in Kubernetes or Docker, or on another network), add it by address. On Windows, the ASCOM Platform's Chooser can create an Alpaca device from:

- **Host**: the server's name or IP address
- **Port**: `11111` (unless the server's owner changed it)
- **Device type**: Safety Monitor
- **Device number**: the Site's Device Number from step 1

Then select it in N.I.N.A. and **Connect**.

Once connected, N.I.N.A. shows the device as Safe or Unsafe. Use the device's settings button to open that Site's status page in a browser (see [step 7](#7-why-is-it-unsafe)).

### N.I.N.A.: Weather

This is optional. In the same profile, open **Equipment → Weather** and add the **ObservingConditions** device the same way, with the **same Device Number**.

### Polaris: Safety Monitor

Needs Polaris v0.98.292 or later.

1. Open the **RIGS** tab, choose **ASCOM / Alpaca** and click **Discover & connect**. Polaris connects _every_ device it finds, so all your Sites get connected, not just the one you're at. That does no harm.
2. Open **Accessories** and find the **Safety Monitor** card. Choose **alpaca-met-no \<Site name\>** for the Site you're at, and click **Connect**.
3. The card shows **✓ SAFE** or **⚠ UNSAFE**. Polaris saves the choice on the rig and connects it again at startup.

> ⚠️ **The cards only list what discovery found.** Adding the server under **Manual host** shows its devices in the ASCOM / Alpaca list, but not on the Safety Monitor or Weather card. If discovery can't reach the server (it runs in Kubernetes, behind Docker's default network, or across a VPN), you can't choose it on these cards. Once chosen, Polaris reconnects by the saved address and doesn't need discovery again. That address is usually the server's IP address, so choose the device again if the server's address changes.

### Polaris: Weather

1. Run **Discover & connect** as above, if you haven't already.
2. On the **Weather** card, set **Driver** to **Alpaca (ASCOM)**. Until discovery has found a weather device, that choice is greyed out and marked _(not discovered)_.
3. Choose **alpaca-met-no \<Site name\>** for the Site you're at, with the **same Device Number** as the Safety Monitor, and click **Connect**.

The card shows the values ([step 4](#4-the-weather-values)), and Polaris saves the choice on the rig. You can still see the raw values under **ℹ** on the device's row in the ASCOM / Alpaca list.

---

## 4. The weather values

| Value          | Unit                | Taken from                                                                         |
| -------------- | ------------------- | ---------------------------------------------------------------------------------- |
| Rain rate      | mm/h                | The Nowcast step covering _now_; otherwise the Locationforecast's amount this hour |
| Temperature    | °C                  | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Humidity       | %                   | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Dew point      | °C                  | Calculated from the temperature and humidity of one of the two                     |
| Wind speed     | m/s (Polaris: km/h) | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Wind gust      | m/s (Polaris: km/h) | The Nowcast's current analysis only                                                |
| Wind direction | degrees (from)      | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Cloud cover    | %                   | MET Norway's hourly **Locationforecast** only, for the hour covering now           |

The Nowcast is always used when it has the value. MET Norway's **Locationforecast**, a weather model updated about hourly, fills in when it doesn't:

- cloud cover, which the Nowcast never has
- the rain rate at a Site outside the radar area (no Radar Coverage), or while the radar is temporarily unavailable
- everything except wind gust, while the Nowcast is missing or stale

Locationforecast values are **for information only and never affect Safe or Unsafe**. A Site outside the radar area stays Safe even if the Locationforecast expects rain there, and the Safety Monitor tells you nothing about rain at such a Site. Locationforecast values change on the hour, not gradually.

The values are instantaneous, not averaged. Nowcast values update every few minutes; Locationforecast values update roughly hourly. _TimeSinceLastUpdate_ for a value gives the age of whichever product it came from.

Pressure, sky brightness, sky quality, sky temperature and star FWHM aren't available. The server reports them as _not implemented_, and the apps show that differently:

- **N.I.N.A.** leaves them blank. If the server can't give a value it would normally have (see [Troubleshooting](#9-troubleshooting)), N.I.N.A. shows an error.
- **Polaris's Weather card** leaves out any value the server can't give, so pressure and the sky values never appear. It shows no rain rate number at all: only a **RAIN** label while the rain rate is above 0. Polaris converts wind speed and gust from m/s to km/h.
- **Polaris's ℹ view** in the ASCOM / Alpaca list shows **0** for all of these cases instead. **A rain rate of 0 there doesn't prove it's dry**: with neither a fresh Nowcast nor a fresh Locationforecast, it still shows 0 mm/h, and cloud cover reads 0 % when the Locationforecast is missing. If a value looks too good, check the Site's page ([step 7](#7-why-is-it-unsafe)).

---

## 5. Moving the rig to another Site

1. Set up and connect the network so your app can reach the server. A VPN back home works fine.
2. Choose the new Site:
   - **N.I.N.A.:** switch to that Site's profile, then connect the Safety Monitor (and Weather).
   - **Polaris:** set Polaris's location for the new place as usual. Then, on the rig's **Safety Monitor** and **Weather** cards, disconnect and choose the new Site's devices ([step 3](#polaris-safety-monitor)), or switch to a rig set up for that Site.

Nothing changes on the server. It polls every Site all the time, so when you arrive it already knows whether rain was seen there recently.

> ⚠️ The one thing to get right is the Device Number. If you connect the Stables while you're at the Summer cabin, you'll get the Stables' weather. After connecting, glance at the device name in your app, or at the Site page.

---

## 6. Reading the Verdict

The Verdict reaches your app through the Safety Monitor, in both N.I.N.A. and Polaris.

The server decides Safe or Unsafe for each Site, and every rig connected to that Site sees the same answer.

A Site is **Unsafe** when any of these hold, checked in this order:

1. **No trustworthy Nowcast (Fail Closed).** Missing or doubtful data is never treated as Safe. That means:
   - no Nowcast has been received yet, or
   - the newest Nowcast is older than the staleness limit (default 15 minutes), for example because met.no or your network is down, or
   - MET Norway reports that **Radar Coverage** is temporarily unavailable for the Site.
2. **Rain is expected.** Some step from now to the end of the **Look-ahead Window** (default 30 minutes) has a rain rate **above** the threshold (default: any rain at all).
3. **The Dry Period isn't over.** After rain has been seen in the Look-ahead Window, the Site stays Unsafe until the window has been dry for the whole **Dry Period** (default 15 minutes). This stops a passing shower from opening and closing the roof again and again. More rain starts the Dry Period over.

Otherwise the Site is **Safe**.

**A Site outside the radar area is always Safe.** If MET Norway reports _no coverage_ for the Site, the Nowcast can never see rain there. Treating that as Unsafe would mean never imaging at that Site, so it is Safe. The Site's page says so. At such a Site the Safety Monitor won't react to rain, so use another rain sensor there.

**A single failed fetch doesn't make a Site Unsafe.** The last good Nowcast keeps counting until it goes stale, so one network hiccup won't close the roof. A long outage will.

**After the server restarts** it has no memory of earlier rain. A Site whose window is dry is Safe straight away, so a server update doesn't trigger safety actions on every rig.

**The settings are on the server.** The Look-ahead Window, rain threshold, Dry Period and staleness limit are set by whoever runs the server, globally or per Site, and your app can't change them. Each Site's page shows the values in effect. If you want your own rules, see [Using it in a sequence](#8-using-it-in-a-sequence).

---

## 7. Why is it Unsafe?

Open the Site's page:

```
http://<server>:11111/setup/v1/safetymonitor/<Device Number>/setup
```

N.I.N.A.'s device settings button opens this page. In Polaris, open it in a browser yourself. It shows:

- the **Verdict** and, in plain words, **why**
- when MET Norway last updated the Nowcast, and how long ago
- when the server last fetched it successfully, and the last error if a fetch failed
- **Radar Coverage**
- the Site's Look-ahead Window, rain threshold, Dry Period and staleness limit

This page is also the place to check whether the weather values are fresh, whichever app you use.

Typical reasons and what they mean:

| Reason on the page                                                                       | Meaning                                                                                              |
| ---------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| _Rain of 0.4 mm/h expected at 21:35Z, within the Look-ahead Window_                      | Rain is forecast within the window (times are UTC).                                                  |
| _Waiting out the Dry Period: rain last seen at 21:40Z; Safe from 21:55Z if it stays dry_ | The rain has moved on; the Site becomes Safe at the time shown unless more rain appears.             |
| _Radar Coverage is 'temporarily unavailable'_                                            | MET Norway's radar can't see this Site right now, so rain can't be ruled out.                        |
| _No Radar Coverage_ (Safe)                                                               | The Site is outside the radar area. It stays Safe whatever the weather.                              |
| _Nowcast is stale: last successful poll at …_                                            | The server hasn't been able to reach met.no recently.                                                |
| _No Nowcast received yet: …_                                                             | The server has just started, or can't reach met.no at all. The text after the colon gives the error. |

---

## 8. Using it in a sequence

### N.I.N.A.

N.I.N.A.'s advanced sequencer has safety instructions and conditions that act on the Safety Monitor, for example waiting until it's safe before starting, or looping only while it's safe. What happens when it turns Unsafe (park the mount, close the roof, stop guiding) is set up in your sequence and observatory equipment, not in alpaca-met-no.

To apply your own threshold (for example, to tolerate drizzle), use the Weather device's **rain rate** in your sequence and treat the Safety Monitor as the server's opinion. Keep in mind that the Safety Monitor also covers the Dry Period and Fail Closed, which the raw rain rate does not.

### Polaris

Polaris's **Safety** trigger and **Loop While Safe** condition have a **Use the safety monitor** option, which is on by default. With the Safety Monitor card connected ([step 3](#polaris-safety-monitor)), the sequence stops when:

- the Site's Verdict is **Unsafe**, or
- the Safety Monitor is **no longer connected**, or stops answering for about 15 seconds. Polaris treats a monitor it can't hear from as Unsafe, so a network drop or a server restart stops the run too ([Troubleshooting](#9-troubleshooting)).

**Polaris applies its own weather limits as well.** The same trigger and condition stop the sequence when the **Weather** device reports cloud cover above **50 %** or wind speed above **40 km/h** (the defaults; you can change or clear them in the sequence). With alpaca-met-no on the Weather card, those are the server's values, so **the Locationforecast's cloud cover can stop a Polaris sequence**, and so can its wind speed when the Nowcast is unavailable. That is Polaris's own rule, separate from the Verdict: the Verdict itself never uses the Locationforecast. A value the server can't give never trips these limits.

Polaris doesn't act on the Weather device's rain rate. Rain stops a Polaris sequence only through the Safety Monitor's Verdict.

---

## 9. Troubleshooting

**Your app doesn't list the server**

- Discovery is a LAN broadcast. It doesn't cross routers or VPNs, and it doesn't reach a server in Kubernetes or behind Docker's default network. Add the server by address instead ([step 3](#3-connecting)).
- The server's owner may have turned discovery off.
- On the server machine, a firewall may be blocking UDP port 32227.
- **Polaris:** the Safety Monitor card says _Run Alpaca Discover to find safety monitors_, or the Weather card's **Alpaca (ASCOM)** driver is marked _(not discovered)_. Those cards only list what discovery found, so adding the server by address doesn't help there ([step 3](#polaris-safety-monitor)).

**Connecting fails with an error about the device number**

- No Site has that Device Number. Check `http://<server>:11111/setup` and fix the device in the N.I.N.A. profile. In Polaris you pick from the devices the server lists, so this doesn't come up.

**The weather values are errors, missing, or 0 in Polaris**

- A value is an error only when neither product can give it: no fresh Nowcast (same reasons as _always Unsafe_ below) **and** no Locationforecast from the last 2 hours. The error message gives both reasons.
- Cloud cover alone failing means the server has no Locationforecast from the last 2 hours. Wind gust alone failing means it has no fresh Nowcast. The Site page's _Observing Conditions_ section shows every value, which product it came from, and the last Location Forecast error. This never affects Safe or Unsafe.
- Polaris's Weather card leaves the value out, and its ℹ view shows 0 instead of an error ([step 4](#4-the-weather-values)).

**Polaris: the sequence stopped after the server restarted**

- The server keeps track of connected clients in memory only, so a restart (or a redeploy) disconnects Polaris. Polaris treats a Safety Monitor that isn't connected as Unsafe, so the Safety trigger or Loop While Safe stops the run, and Polaris doesn't reconnect by itself.
- Press **Connect** again on the Safety Monitor card, and on the Weather card, then restart the sequence. The card shows _Not answering_ while it is disconnected.

**Polaris: two Polaris installs at one Site disconnect each other**

- Every Polaris install identifies itself to the server the same way, so the server sees them as one client. When one disconnects the Safety Monitor or Weather device, the other is disconnected too, and its sequence stops. Reconnect it on the card.
- The same applies within one install: disconnecting the ObservingConditions row in the ASCOM / Alpaca list also disconnects the Weather card's device.

**It's always Unsafe**

- Open the Site's page ([step 7](#7-why-is-it-unsafe)) and read the reason.
- _No Nowcast received yet_ or _stale_: the server can't reach api.met.no. That's a network or server problem, not weather.
- _Radar Coverage is 'temporarily unavailable'_: MET Norway's radar is down for the Site. It should clear on its own.
- _Dry Period_: wait until the time shown.

**It says Unsafe but the sky is clear**

- Rain is forecast within the Look-ahead Window, or the Dry Period after earlier rain isn't over yet. The page says which, and when that changes.
- **Polaris:** if the Safety Monitor card shows SAFE but the sequence still stopped, the log names the reason. It may be Polaris's own cloud cover or wind limit ([step 8](#polaris)).

**IsSafe is false although the page says Safe**

- Make sure the Safety Monitor is **connected** in your app. A device that isn't connected always reads as not safe.

**It says Safe, or shows no rain, but it's raining**

- The Nowcast is a radar estimate and can miss light or very local showers. Don't make alpaca-met-no your only protection for valuable equipment; a physical rain sensor is a good companion.

---

## Credits

Weather data from [MET Norway](https://www.met.no/) ([api.met.no](https://api.met.no/)), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

alpaca-met-no is not affiliated with or endorsed by MET Norway, the ASCOM Initiative, the N.I.N.A. project or the Polaris project.
