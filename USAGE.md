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

|                     | N.I.N.A.                                                       | Polaris                                                           |
| ------------------- | -------------------------------------------------------------- | ----------------------------------------------------------------- |
| Safety Monitor      | Yes: shows Safe/Unsafe, and sequences can close up when Unsafe | Read the Verdict on the Site page ([step 7](#7-why-is-it-unsafe)) |
| Weather values      | Yes: on the Weather panel, and usable in sequences             | Yes: in the RIGS tab's ASCOM / Alpaca device list                 |
| Remembers your Site | Yes, per N.I.N.A. profile                                      | You pick the Site when you connect                                |

The Polaris column was checked against the Polaris source in November 2026, so it may have changed since.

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

### Polaris: choose the Site when you connect

Polaris keeps one location per profile, and you connect the Alpaca weather device from the RIGS tab. You choose the Site there, by picking the device whose number is that Site's Device Number ([step 3](#polaris-weather)).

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

### Polaris: Weather

1. Open the **RIGS** tab and choose **ASCOM / Alpaca**.
2. Add the server one of two ways:
   - **Discovery:** click **Discover & connect**. Polaris connects _every_ device it finds, so all your Sites get connected, not just the one you're at. That does no harm, but make sure you read the right one.
   - **Manual:** click **Show details** (the fields are already visible if discovery found nothing). Enter the server's address in **Manual host** and `11111` in **Port**, then click **List devices**. Find the **ObservingConditions** row whose **#** is your Site's Device Number ([step 1](#1-find-your-sites-device-number)) and click **Connect**.
3. Click **ℹ** on that row to see the current values.

> The values appear under **ℹ** in this device list. The RIGS tab's **Weather** card is for INDI weather devices.

---

## 4. The weather values

| Value          | Unit           | Taken from                                                                         |
| -------------- | -------------- | ---------------------------------------------------------------------------------- |
| Rain rate      | mm/h           | The Nowcast step covering _now_; otherwise the Locationforecast's amount this hour |
| Temperature    | °C             | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Humidity       | %              | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Dew point      | °C             | Calculated from the temperature and humidity of one of the two                     |
| Wind speed     | m/s            | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Wind gust      | m/s            | The Nowcast's current analysis only                                                |
| Wind direction | degrees (from) | The Nowcast's current analysis; otherwise the Locationforecast                     |
| Cloud cover    | %              | MET Norway's hourly **Locationforecast** only, for the hour covering now           |

The Nowcast is always used when it has the value. MET Norway's **Locationforecast**, a weather model updated about hourly, fills in when it doesn't:

- cloud cover, which the Nowcast never has
- the rain rate at a Site outside the radar area (no Radar Coverage), or while the radar is temporarily unavailable
- everything except wind gust, while the Nowcast is missing or stale

Locationforecast values are **for information only and never affect Safe or Unsafe**. A Site outside the radar area stays Safe even if the Locationforecast expects rain there, and the Safety Monitor tells you nothing about rain at such a Site. Locationforecast values change on the hour, not gradually.

The values are instantaneous, not averaged. Nowcast values update every few minutes; Locationforecast values update roughly hourly. _TimeSinceLastUpdate_ for a value gives the age of whichever product it came from.

Pressure, sky brightness, sky quality, sky temperature and star FWHM aren't available. The server reports them as _not implemented_, and the apps show that differently:

- **N.I.N.A.** leaves them blank. If the server can't give a value it would normally have (see [Troubleshooting](#9-troubleshooting)), N.I.N.A. shows an error.
- **Polaris** shows **0** for all of these cases. Pressure and the sky values always read 0. **A rain rate of 0 doesn't prove it's dry**: with neither a fresh Nowcast nor a fresh Locationforecast, Polaris still shows 0 mm/h. Cloud cover reads 0 % in the same way when the Locationforecast is missing. If a value looks too good, check the Site's page ([step 7](#7-why-is-it-unsafe)).

---

## 5. Moving the rig to another Site

1. Set up and connect the network so your app can reach the server. A VPN back home works fine.
2. Choose the new Site:
   - **N.I.N.A.:** switch to that Site's profile, then connect the Safety Monitor (and Weather).
   - **Polaris:** set Polaris's location for the new place as usual, then connect the ObservingConditions device with the new Site's Device Number ([step 3](#polaris-weather)).

Nothing changes on the server. It polls every Site all the time, so when you arrive it already knows whether rain was seen there recently.

> ⚠️ The one thing to get right is the Device Number. If you connect the Stables while you're at the Summer cabin, you'll get the Stables' weather. After connecting, glance at the device name in your app, or at the Site page.

---

## 6. Reading the Verdict

The Verdict reaches your app through the Safety Monitor, so this applies to **N.I.N.A.** Polaris users can still read the Verdict on the Site's page ([step 7](#7-why-is-it-unsafe)).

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

Polaris's safety trigger and _loop while safe_ condition work with an INDI weather device. alpaca-met-no's values are for viewing in Polaris, so set up rig protection there with an INDI weather or rain sensor.

---

## 9. Troubleshooting

**Your app doesn't list the server**

- Discovery is a LAN broadcast. It doesn't cross routers or VPNs, and it doesn't reach a server in Kubernetes or behind Docker's default network. Add the server by address instead ([step 3](#3-connecting)).
- The server's owner may have turned discovery off.
- On the server machine, a firewall may be blocking UDP port 32227.

**Connecting fails with an error about the device number**

- No Site has that Device Number. Check `http://<server>:11111/setup` and fix the device in the N.I.N.A. profile. In Polaris you pick from the devices the server lists, so this doesn't come up.

**The weather values are errors, or 0 in Polaris**

- A value is an error only when neither product can give it: no fresh Nowcast (same reasons as _always Unsafe_ below) **and** no Locationforecast from the last 2 hours. The error message gives both reasons.
- Cloud cover alone failing means the server has no Locationforecast from the last 2 hours. Wind gust alone failing means it has no fresh Nowcast. The Site page's _Observing Conditions_ section shows every value, which product it came from, and the last Location Forecast error. This never affects Safe or Unsafe.
- Polaris shows 0 instead of an error in both cases ([step 4](#4-the-weather-values)).

**Polaris: alpaca-met-no isn't on the Weather card**

- That card is for INDI weather devices. Alpaca weather devices are in the RIGS tab's ASCOM / Alpaca device list ([step 3](#polaris-weather)).

**It's always Unsafe** (N.I.N.A.)

- Open the Site's page ([step 7](#7-why-is-it-unsafe)) and read the reason.
- _No Nowcast received yet_ or _stale_: the server can't reach api.met.no. That's a network or server problem, not weather.
- _Radar Coverage is 'temporarily unavailable'_: MET Norway's radar is down for the Site. It should clear on its own.
- _Dry Period_: wait until the time shown.

**It says Unsafe but the sky is clear** (N.I.N.A.)

- Rain is forecast within the Look-ahead Window, or the Dry Period after earlier rain isn't over yet. The page says which, and when that changes.

**IsSafe is false although the page says Safe** (N.I.N.A.)

- Make sure the Safety Monitor is **connected** in N.I.N.A. A device that isn't connected always reads as not safe.

**It says Safe, or shows no rain, but it's raining**

- The Nowcast is a radar estimate and can miss light or very local showers. Don't make alpaca-met-no your only protection for valuable equipment; a physical rain sensor is a good companion.

---

## Credits

Weather data from [MET Norway](https://www.met.no/) ([api.met.no](https://api.met.no/)), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

alpaca-met-no is not affiliated with or endorsed by MET Norway, the ASCOM Initiative, the N.I.N.A. project or the Polaris project.
