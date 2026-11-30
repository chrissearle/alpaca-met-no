# Using alpaca-met-no with N.I.N.A.

This guide is for the imager at the telescope. It covers how to connect N.I.N.A. to alpaca-met-no, what the server's answers mean, and what to do when something looks wrong.

To install, configure or deploy the server, see the [README](README.md). This guide assumes a server is already running and that you know its address (for example `http://alpaca-server:11111`).

---

## What it tells you

alpaca-met-no watches MET Norway's radar **Nowcast** for each **Site** (a named place you image from, such as *Home* or *Summer cabin*). The Nowcast estimates rain in 5-minute steps for the next two hours. From it, the server gives each Site a **Verdict**:

- **Safe**: no rain is expected soon, and the data is fresh and trustworthy.
- **Unsafe**: rain is on its way, rain was seen recently, or the server can't vouch for the data.

N.I.N.A. reads the Verdict through a **Safety Monitor** device and can close up when it turns Unsafe. A second device, **Weather**, shows the current rain rate, temperature, humidity, dew point and wind from the same Nowcast.

It is a forecast from radar, not a rain sensor on your roof. It covers **the Nordic area only**.

---

## 1. Find your Site's Device Number

Every Site has a fixed **Device Number**, and that number is how N.I.N.A. tells the server where you are. Home is 0. The others are whatever the server's owner chose.

Open the server's Site list in a browser:

```
http://<server>:11111/setup
```

It shows each Site's Device Number, name, coordinates and current Verdict. Note the number for each place you image from.

> The numbers never change when Sites are added or removed, so a profile set up once stays correct.

---

## 2. One N.I.N.A. profile per Site

N.I.N.A. can't send its location to an Alpaca safety device, so **the Device Number you connect to is the Site you're at**. This fits the way N.I.N.A. already works with profiles. Make one profile per place:

| N.I.N.A. profile | Profile location | Safety Monitor | Weather |
|---|---|---|---|
| Home | Home's latitude/longitude | alpaca-met-no Home (Device Number 0) | Device Number 0 |
| Stables | Stables' latitude/longitude | alpaca-met-no Stables (Device Number 1) | Device Number 1 |
| Summer cabin | … | Device Number 2 | Device Number 2 |

Each profile already holds that place's latitude and longitude for the mount. Pointing the same profile at the matching Device Number means the mount and the rain warning always agree on where you are.

---

## 3. Add the Safety Monitor

In the profile for a Site, open **Equipment → Safety Monitor**.

**If the server is on your local network and discovery is on**, N.I.N.A. finds it by itself. Refresh the device list and choose **alpaca-met-no \<Site name\>** for this profile's Site. The Site name is part of the device name, so you don't need to remember numbers.

**If N.I.N.A. doesn't list it** (common when the server runs in Kubernetes or Docker, or on another network), add it by address. On Windows, the ASCOM Platform's Chooser can create an Alpaca device from:

- **Host**: the server's name or IP address
- **Port**: `11111` (unless the server's owner changed it)
- **Device type**: Safety Monitor
- **Device number**: the Site's Device Number from step 1

Then select it in N.I.N.A. and **Connect**.

Once connected, N.I.N.A. shows the device as Safe or Unsafe. Use the device's settings button to open that Site's status page in a browser (see [step 7](#7-why-is-it-unsafe)).

---

## 4. Add the Weather device (optional)

In the same profile, open **Equipment → Weather** and add the **ObservingConditions** device the same way, with the **same Device Number**.

| Value | Unit | Taken from |
|---|---|---|
| Rain rate | mm/h | The Nowcast step covering *now* |
| Temperature | °C | The Nowcast's current analysis |
| Humidity | % | The Nowcast's current analysis |
| Dew point | °C | Calculated from temperature and humidity |
| Wind speed and gust | m/s | The Nowcast's current analysis |
| Wind direction | degrees (from) | The Nowcast's current analysis |
| Cloud cover | % | MET Norway's hourly **Locationforecast**, for the hour covering now |

The Nowcast has no cloud cover, so that value comes from the Locationforecast, a weather model updated about hourly. It is **for information only and never affects Safe or Unsafe**. Use it in your own sequence conditions if you like ([step 8](#8-using-it-in-a-sequence)). It changes on the hour, not gradually.

Pressure, sky brightness, sky quality, sky temperature and star FWHM aren't available. They are reported as *not implemented* and N.I.N.A. leaves them blank.

The values are instantaneous, not averaged. The Nowcast values update every few minutes; cloud cover updates when the Locationforecast does, roughly hourly.

---

## 5. Moving the rig to another Site

1. Set up and connect the network so N.I.N.A. can reach the server. A VPN back home works fine.
2. In N.I.N.A., **switch to that Site's profile**.
3. Connect the Safety Monitor (and Weather).

Nothing changes on the server. It polls every Site all the time, so when you arrive it already knows whether rain was seen there recently.

> ⚠️ The one thing to get right is the profile. If you connect the Stables profile while you're at the Summer cabin, you'll get the Stables' weather. Glance at the device name in N.I.N.A., or the Site page, after connecting.

---

## 6. Reading the Verdict

The server decides Safe or Unsafe for each Site, and every rig connected to that Site sees the same answer.

A Site is **Unsafe** when any of these hold, checked in this order:

1. **No trustworthy Nowcast (Fail Closed).** Missing or doubtful data is never treated as Safe. That means:
   - no Nowcast has been received yet, or
   - the newest Nowcast is older than the staleness limit (default 15 minutes), for example because met.no or your network is down, or
   - MET Norway reports that **Radar Coverage** isn't available for the Site right now.
2. **Rain is expected.** Some step from now to the end of the **Look-ahead Window** (default 30 minutes) has a rain rate **above** the threshold (default: any rain at all).
3. **The Dry Period isn't over.** After rain has been seen in the Look-ahead Window, the Site stays Unsafe until the window has been dry for the whole **Dry Period** (default 15 minutes). This stops a passing shower from opening and closing the roof again and again. More rain starts the Dry Period over.

Otherwise the Site is **Safe**.

**A single failed fetch doesn't make a Site Unsafe.** The last good Nowcast keeps counting until it goes stale, so one network hiccup won't close the roof. A long outage will.

**After the server restarts** it has no memory of earlier rain. A Site whose window is dry is Safe straight away, so a server update doesn't trigger safety actions on every rig.

**The settings are on the server.** The Look-ahead Window, rain threshold, Dry Period and staleness limit are set by whoever runs the server, globally or per Site, and N.I.N.A. can't change them. Each Site's page shows the values in effect. If you want your own rules, see [Using it in a sequence](#8-using-it-in-a-sequence).

---

## 7. Why is it Unsafe?

Open the Site's page:

```
http://<server>:11111/setup/v1/safetymonitor/<Device Number>/setup
```

This is the page N.I.N.A.'s device settings button opens. It shows:

- the **Verdict** and, in plain words, **why**
- when MET Norway last updated the Nowcast, and how long ago
- when the server last fetched it successfully, and the last error if a fetch failed
- **Radar Coverage**
- the Site's Look-ahead Window, rain threshold, Dry Period and staleness limit

Typical reasons and what they mean:

| Reason on the page | Meaning |
|---|---|
| *Rain of 0.4 mm/h expected at 21:35Z, within the Look-ahead Window* | Rain is forecast within the window (times are UTC). |
| *Waiting out the Dry Period: rain last seen at 21:40Z; Safe from 21:55Z if it stays dry* | The rain has moved on; the Site becomes Safe at the time shown unless more rain appears. |
| *Radar Coverage is 'temporarily unavailable'* | MET Norway's radar can't see this Site right now, so rain can't be ruled out. |
| *Nowcast is stale: last successful poll at …* | The server hasn't been able to reach met.no recently. |
| *No Nowcast received yet: …* | The server has just started, or can't reach met.no at all. The text after the colon gives the error. |

---

## 8. Using it in a sequence

N.I.N.A.'s advanced sequencer has safety instructions and conditions that act on the Safety Monitor, for example waiting until it's safe before starting, or looping only while it's safe. What happens when it turns Unsafe (park the mount, close the roof, stop guiding) is set up in your sequence and observatory equipment, not in alpaca-met-no.

To apply your own threshold (for example, to tolerate drizzle), use the Weather device's **rain rate** in your sequence and treat the Safety Monitor as the server's opinion. Keep in mind that the Safety Monitor also covers the Dry Period and Fail Closed, which the raw rain rate does not.

---

## 9. Troubleshooting

**N.I.N.A. doesn't list the server**
- Discovery is a LAN broadcast. It doesn't cross routers or VPNs, and it doesn't reach a server in Kubernetes or behind Docker's default network. Add the device by address instead ([step 3](#3-add-the-safety-monitor)).
- The server's owner may have turned discovery off.
- On the server machine, a firewall may be blocking UDP port 32227.

**Connecting fails with an error about the device number**
- No Site has that Device Number. Check `http://<server>:11111/setup` and fix the device in the profile.

**It's always Unsafe**
- Open the Site's page ([step 7](#7-why-is-it-unsafe)) and read the reason.
- *No Nowcast received yet* or *stale*: the server can't reach api.met.no. That's a network or server problem, not weather.
- *Radar Coverage*: check whether the Site is inside the Nordic radar area.
- *Dry Period*: wait until the time shown.

**It says Unsafe but the sky is clear**
- Rain is forecast within the Look-ahead Window, or the Dry Period after earlier rain isn't over yet. The page says which, and when that changes.

**The Weather panel shows errors instead of values**
- The server has no fresh Nowcast for the Site (same reasons as *always Unsafe*). Rain rate alone erroring means Radar Coverage is unavailable; the other values still work.
- Cloud cover alone erroring means the server has no Locationforecast from the last 2 hours. The Site page's *Cloud cover* section shows the last error. This never affects Safe or Unsafe.

**It says Safe but it's raining**
- The Nowcast is a radar estimate and can miss light or very local showers. Don't make alpaca-met-no your only protection for valuable equipment; a physical rain sensor is a good companion.

**IsSafe is false although the page says Safe**
- Make sure the Safety Monitor is **connected** in N.I.N.A. A device that isn't connected always reads as not safe.

---

## Credits

Weather data from [MET Norway](https://www.met.no/) ([api.met.no](https://api.met.no/)), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).

alpaca-met-no is not affiliated with or endorsed by MET Norway, the ASCOM Initiative or the N.I.N.A. project.
