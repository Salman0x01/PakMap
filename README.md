# PakMap

**An offline-first, lightweight car navigator for old Android head units** — built for a
Honda Civic 2021 (Pakistan) infotainment unit running **Android 6, 750 MB RAM, no Play Store,
no internet**. 3D map with buildings, GTA-style chase camera, a driver's-seat view, voice
guidance, speed-limit warnings, offline search and routing for all of Pakistan — plus an
optional **online map** (free, updated weekly) when the head unit has Wi-Fi.

Everything runs on the head unit itself. No account, no Google services, no tracking.

> Status: preview. Free and open source under the **GNU GPL v3** ([LICENSE](LICENSE)). Data and
> components are open too (OpenStreetMap, Overture Maps, BRouter, Mapsforge VTM) — see
> [Credits & licences](#credits--licences).

![Driving with the radar mini-map](docs/screenshots/drive-2d-radar.png)

---

## Contents

- [The problem](#the-problem) · [Who it is for](#who-it-is-for)
- [Screenshots](#screenshots)
- [Capabilities](#capabilities)
- [Requirements](#requirements)
- [Installing in the car](#installing-in-the-car) · [Online mode — no map files needed](#online-mode--no-map-files-needed)
- [Using PakMap](#using-pakmap)
- [Settings](#settings) · full reference: **[docs/CONFIGURATION.md](docs/CONFIGURATION.md)**
- [Head-unit tools](#head-unit-tools)
- [Building the app](#building-the-app)
- [Building the maps](#building-the-maps) (base map, 3D buildings, search, routing) · [Other countries](#other-countries)
- [Let an AI agent do it](#let-an-ai-agent-do-it) — copy-paste prompts for Claude Code and similar agents
- [Project structure](#project-structure)
- [Testing](#testing)
- [Privacy & security](#privacy--security)
- [Known limitations](#known-limitations)
- [Credits & licences](#credits--licences) · [Licence](#licence) · [Contact](#contact)

> **Don't want to do the technical steps yourself?** Every build, data and setup job in this
> README has a ready-to-paste prompt for an AI coding agent (Claude Code or similar) in
> **[docs/AI_PROMPTS.md](docs/AI_PROMPTS.md)** — paste it, fill in your country, and the agent
> does the job and checks the result. See [Let an AI agent do it](#let-an-ai-agent-do-it).

> 🌐 **No map files? Just install the APK and connect Wi-Fi** (e.g. your phone's hotspot): with
> the default *Auto* map source PakMap downloads the map automatically and caches it.
> See [Online mode](#online-mode--no-map-files-needed).

> 📦 **Want the ready-made Pakistan data set** (map, 3D buildings, search, routing — ~1.7 GB)?
> Email **[salman@xhack.io](mailto:salman@xhack.io)** and I will send it to you.

---

## The problem

Millions of cars in Pakistan (and many other countries) have an **Android head unit** —
factory-fitted or dealer-installed — that is several years old:

- **Old Android** (often 6.0), **little memory** (750 MB – 1 GB), a weak 32-bit chip, a
  1024 × 600 screen and **no Google Play Store** (or one too old to install anything).
- **Live map apps stop working**: they need a newer Android, Google services, a data
  connection, or a subscription. Google Maps and Waze won't install; the pre-installed
  navigation is outdated or Chinese-only; paid apps (e.g. Sygic) come with ads and licences.
- **No internet in the car** most of the time, and mobile data is expensive for maps.
- The unit's **GPS is mediocre**: positions arrive late and drift 10–40 m, so ordinary apps
  draw the car beside the road, stutter, or face the wrong way.
- **OpenStreetMap has very few buildings** in Pakistan, so offline maps look empty.

So a perfectly good screen in the dashboard ends up showing a black screen or the radio.

**PakMap's answer:** a small app that is installed from a USB stick, needs **no internet, no
account and no Google**, runs smoothly on that old hardware, and carries the whole country
offline — a modern 3D map with real buildings, search, turn-by-turn voice navigation and
speed-limit warnings — while correcting the unit's GPS weaknesses in software.

## Who it is for

- **Drivers with an older Android head unit** (Android 6 or newer) whose navigation no longer
  works or never did — especially in Pakistan, where it ships with a complete data set.
- **People who drive offline** — no data plan in the car, rural roads, long trips between cities.
- **Anyone who wants speed-limit awareness** with clear warnings, on motorways and in town.
- **Tinkerers** who want to understand their unit: the built-in report, camera check and MCU
  listener show what hardware and signals a head unit really has.
- **Developers and mappers in other countries**: the code is open (GPL-3.0) and the data
  pipeline is documented, so you can build a complete offline data set for your own country
  ([Other countries](#other-countries)).

---

## Screenshots

All screenshots are real, taken from the app running in an emulator configured like the head
unit (1024 × 600, 160 dpi, Android 6), driving simulated routes on real roads in Peshawar.

| 3D chase view, close | Driver's-seat (cockpit) view |
|---|---|
| ![3D close](docs/screenshots/drive-3d-close.png) | ![Cockpit](docs/screenshots/cockpit-view.png) |

| 3D buildings — Lahore | 3D buildings — Warsak Road, Peshawar |
|---|---|
| ![Lahore](docs/screenshots/3d-buildings-lahore.png) | ![Warsak](docs/screenshots/3d-buildings-warsak.png) |

| Navigating: route, radar with waypoint | Route overview with turn badge and on-road arrow |
|---|---|
| ![Navigation](docs/screenshots/navigation-radar-waypoint.png) | ![Turn](docs/screenshots/route-overview-turn.png) |

| Offline search | Route preview |
|---|---|
| ![Search](docs/screenshots/search.png) | ![Route preview](docs/screenshots/route-preview.png) |

| Nearby places by type | Place badges on the map |
|---|---|
| ![Places](docs/screenshots/places-nearby.png) | ![Badges](docs/screenshots/place-badges.png) |

| Trip meter (This drive / Trip A) | Settings |
|---|---|
| ![Trip meter](docs/screenshots/trip-meter.png) | ![Settings](docs/screenshots/settings.png) |

| Head-unit report | Listen to MCU (car signals test) |
|---|---|
| ![Report](docs/screenshots/head-unit-report.png) | ![MCU](docs/screenshots/mcu-listen.png) |

---

## Capabilities

### Map & display
- **Offline vector map of all of Pakistan** (OpenStreetMap), crisp at 160 dpi, day and night
  themes with calm, eye-friendly colours (bluish dark at night); **auto night** from
  sunrise/sunset at your position.
- **Online map (optional)** — Settings → Map → *Map source*: **Auto** (offline map, or online
  when none is installed), **Offline**, or **Online**. Uses **OpenFreeMap** (free, no account
  or key, OpenStreetMap refreshed weekly) with the same day/night colours as the offline map
  and 3D buildings; your offline 3D-buildings file is drawn on top when installed. Tiles are
  cached (size adjustable), so areas already seen keep working without internet; newer map
  data is picked up automatically.
- **3D buildings for the whole country** — 52.8 million footprints from Overture Maps (Google
  Open Buildings + Microsoft + OSM), drawn right up to the road edge; fuel stations and car
  parks are kept clear.
- **Three camera views** (one button cycles them):
  - **3D chase** — GTA-style, behind and above the car (default);
  - **Cockpit (FPP)** — from the driver's seat of the Civic, eye level on the road, with the
    car's dashboard drawn over the map;
  - **2D** — flat, heading-up.
- **The car** — a real 3D Civic Type R model rendered to sprites (rear view in 3D, top view in
  2D), sized to the road and growing/shrinking with zoom.
- **Smart zoom** — close when slow or stopped, smoothly further out as speed rises (and back),
  in calm steps so the 3D map isn't re-rendered constantly. While you zoom, a readout shows
  the magnification and level (**2× · zoom 19.0**, **1× AUTO** at the automatic zoom).
- **Recenter** — always-visible button; returns to the automatic zoom (or keeps your zoom —
  your choice in Settings); after panning, the map also returns to the car by itself while
  driving (time configurable).
- **Gestures** — drag, pinch zoom, two-finger rotate, mouse wheel; the camera never fights you.
- **GTA-style radar** — round mini-map (bottom-left): roads around you, heading-up, your route
  in violet, the destination as a waypoint pin (on the rim, pointing at it, when far away).
  Hand-drawn and cached: ~2 % CPU.
- **Map text size** — Normal / Large / X-Large.

### Driving data
- **GPS straight from the chip** (no Google): heading from the chip, or from the last metres
  driven when creeping, and remembered across restarts so the map faces the right way at once.
- **Speed** that reacts within a second, ignores parked GPS noise, and survives late or
  bursty GPS readings.
- **Keeps the car on the road** — corrects GPS drift (often 10–40 m on head units) by drawing
  the car on the matched road; one-way aware (picks your side of a dual carriageway), sticky
  to the road you are on, never snaps you onto a street when parked off-road.
- **Smooth motion** — 30 fps dead-reckoning between readings; at speed the car never jumps back.
- **Road name and speed limit** on screen: signed limits from the map, else per-road-type
  defaults you can edit (motorway 120, national highway 80, main road 70, …).

### Speed warnings
- Red frame + escalating beeps: every 10 s up to 10 km/h over, 5 s when 10–20 over, 2 s
  beyond (all adjustable), and spoken **"Speed limit 70. Slow down!"** every 5 s (on/off).
- **Built-in voice** — the warning is spoken by PakMap's own recorded voice, so it works on
  head units **without a text-to-speech engine** (many Android 6 units have none, and then you
  would only hear beeps). Settings → Speed alerts → *Use PakMap's own voice*.
- Tolerance setting (warn only above the limit by N km/h); sound never freezes the screen.

### Search & places
- **Offline search** of 310,000 places: cities, towns, villages, areas, roads, shops,
  restaurants, banks, hospitals, mosques… **nearest first, then further**; a city name typed
  exactly still shows the city first. Coordinates (`33.71, 73.06`) work too.
- **Places panel** — tap types (Fuel, Food, Hotels, Hospitals, Pharmacy, ATM/Bank, Police,
  Mosques, Parking, Car service, Markets, Shops): the map zooms out to show the nearest ones
  around you as tappable badges, and they are listed nearest first; tap one to drive there.
  Places come from OpenStreetMap **and Overture Maps Places** (Meta, Microsoft, Foursquare…),
  merged and de-duplicated.
- **Home / Work** shortcuts; long-press anywhere on the map to drive there or save it.

### Navigation
- **Offline routing** for the whole country (BRouter), fast or economical profile, avoid
  tolls / motorways.
- **Voice guidance** (Android text-to-speech, ducks the radio), turn card with distance,
  "then …" hints, ETA / time / distance chip.
- **Turn arrows painted on the road** before each turn, plus a turn badge at the junction.
- **Stops** — add, remove, reorder via the trip panel; overview of the whole route.
- **Automatic, safe re-routing** — waits for a real deviation (≥ 2 s), starts in your driving
  direction, and after a missed U-turn says *"Make a U-turn when it is safe and allowed"* —
  never "U-turn now".

### Trips
- **Trip meter** (tap the speedometer): **This drive** (resets every car start) and **Trip A**
  (keeps adding up until you tap Reset) — distance, average moving speed, top speed, time.
- Trips are recorded automatically to the on-device logbook.

### Head-unit tools
- **Head-unit report** — every detail about the unit on one screen (hardware, Android build,
  memory, storage and mounts, display, GPS, sensors, cameras, USB, Bluetooth, audio, input
  devices, installed apps, all system properties, car-data/CAN traces); save to USB.
- **Camera check** — lists and previews every camera Android exposes; *Scan all* saves a
  snapshot and the hidden parameters of each, plus the vendor camera config files.
- **Listen to MCU** — records the head unit's serial ports (MCU link, GPS) for 60 s with
  P / R / N / D / LIGHTS / BUTTON marks, written live to USB, to decode car signals.
- **Phone app button** — one tap opens your CarPlay / phone-projection app.

### Starts with the car
- **Opens by itself** when the head unit boots or wakes from standby as the ignition comes on
  (most head units sleep rather than reboot), after a short adjustable delay so the unit's
  Bluetooth app doesn't cover it. No need to press the navigation button; it still works too.

### Built for old hardware
- Android 6 (API 23) minimum, lint-enforced; 32-bit ARM; GL ES 2.0.
- ~40 MB RAM in use, ~2 % CPU while driving (emulator measurement).
- Reads maps from **internal storage, SD card or USB stick** — including vendor mount paths
  like `/storage/udisk` and FAT32 upper-case names (`PAKISTAN.MAP`).

---

## Requirements

| | |
|---|---|
| Android | 6.0 or newer (API 23+) |
| CPU / GPU | ARMv7 or ARM64 (x86_64 for emulators), OpenGL ES 2.0 |
| RAM | 750 MB+ (uses ~40 MB) |
| Storage | ~2 GB for all of Pakistan (map, 3D buildings, search, routing) |
| GPS | Built-in GPS (no Google Play Services needed) |
| Internet | Not needed (optional: Wi-Fi / phone hotspot for the online map) |

Tested target: **Faurecia-Coagent CA9001-WL** (Allwinner T3, Android 6.0.1) in a Honda Civic 2021.

---

## Installing in the car

> 🤖 AI agent: [prompt 5 — Prepare a USB stick](docs/AI_PROMPTS.md#5-prepare-a-usb-stick-for-the-head-unit)
> (it confirms the right disk with you before formatting).

1. Format a USB stick as **FAT32 with an MBR partition table** (one partition). Old head units
   can't read GPT, exFAT or "bootable" sticks made with Rufus.
   On Windows (as administrator, check the disk number first!):
   `Clear-Disk -Number N -RemoveData` → `Initialize-Disk -Number N -PartitionStyle MBR`
   → `New-Partition -DiskNumber N -UseMaximumSize -AssignDriveLetter | Format-Volume -FileSystem FAT32`.
2. Copy to the **top level** of the stick:

   ```
   PakMap-<version>.apk
   PakMap/
   ├── maps/
   │   ├── pakistan.map              (roads, places — ~190 MB)
   │   └── pakistan-buildings.map    (3D buildings — ~1.3 GB, optional)
   ├── search/
   │   └── pakistan-search.db        (~65 MB)
   └── routing/
       └── segments4/*.rd5           (13 files, ~165 MB)
   ```

   The same `PakMap` folder also works on internal storage or an SD card. Don't keep two
   copies of a buildings file (they would be drawn twice).
3. On the head unit: **Settings → Security → Unknown sources: ON**. If the unit offers to
   "SET UP" the stick, **don't** — that can format it.
4. Open the stick in the file manager, tap the APK, **Install**. Start PakMap and allow
   **Location** and **Storage**.
5. First GPS fix needs open sky and can take 1–5 minutes (`GPS searching` → `GPS ±N m`).
6. From now on PakMap **opens by itself when the car starts** (Settings → Head unit to change
   or turn off). Open it once after installing — Android doesn't auto-start apps never opened.

Updating: install a newer APK over the old one (same signing key) — settings, Trip A and saved
places are kept.

---

## Online mode — no map files needed

PakMap works **without any map files** when the head unit has internet (Wi-Fi, or your phone's
hotspot). With the default map source **Auto**, if no offline map is found the app **downloads
the map automatically** from [OpenFreeMap](https://openfreemap.org) (free, no account or key,
OpenStreetMap data refreshed about weekly) and keeps it in a cache — so places you have driven
keep working when the connection drops.

**Quickest start:** install the APK → connect the head unit to Wi-Fi → open PakMap. That's it.

| Settings → Map → *Map source* | Behaviour |
|---|---|
| **Auto** (default) | Offline map if installed, otherwise the online map (downloaded automatically) |
| **Offline** | Only files from the USB stick / SD card / internal storage; no internet use at all |
| **Online** | Always the online map; your offline 3D-buildings file is still drawn on top |

- Same day/night colours and 3D buildings as the offline map; newer map data is picked up by
  itself, no update needed.
- **Online map storage** (Settings → Map, default 500 MB) caps the tile cache; oldest tiles
  are dropped first.
- No internet and nothing cached yet: PakMap uses the offline map if there is one, otherwise it
  asks you to connect and reopen.
- For the **full experience** keep the offline files too: search and the Places panel need
  `search/*.db`, turn-by-turn needs `routing/`, and the radar, speed-limit sign and
  keep-on-road need the offline `.map`. Pakistan has few buildings online, so the
  `*-buildings.map` overlay is what makes the city 3D.

Details (how loading, caching and fallback work, privacy): [docs/CONFIGURATION.md §2](docs/CONFIGURATION.md#2-map-source-offline-online-automatic).

---

## Using PakMap

| Control | Where | What it does |
|---|---|---|
| 🔍 | top right | Search places; Home / Work |
| ⛽ | top right | Places panel (types to highlight, nearest list) |
| ⚙ | top right | Settings |
| ◎ | right column | Back to the car (dimmed when already following); back to automatic zoom unless turned off in Settings. Shows the zoom (e.g. **2×**) while it isn't the automatic one |
| + / − | right column | Zoom (while following, sets the follow zoom); shows **2× · zoom 19.0** while zooming |
| 3D / FPP / 2D | right column | Cycle camera views |
| ☀ / ☾ | right column | Day / night colours |
| Speedometer | bottom left | Tap: trip meter |
| Radar | bottom left | GTA-style mini-map |
| Long-press map | anywhere | Drive here / add stop / save as Home or Work |

**Navigating:** search or long-press → **Go** → route preview (time, distance, ETA, avoid
tolls) → **Start**. While guiding: ☰ opens the trip panel (stops, re-route, overview), 🔊
mutes voice, ✕ ends navigation. Arrival is announced and the route clears itself.

---

## Settings

Every value is configurable; nothing important is hard-coded. Settings are grouped in tabs
(left rail) so any setting is two taps away. Defaults, ranges, storage keys, data folders and
build options for everything: **[docs/CONFIGURATION.md](docs/CONFIGURATION.md)**.

| Tab | Settings |
|---|---|
| Speed alerts | warn on/off · tolerance (km/h) · beep on/off · beep interval up to 10 / 10–20 / over 20 km/h over · spoken warning on/off · voice interval · use signed limits from the map |
| Speed limits | motorway · national highway · ramps · main roads · secondary · local · residential · service · living streets |
| Navigation | voice guidance · re-route automatically · avoid tolls · avoid motorways |
| Map | map source (Auto / Offline / Online) · online map storage (MB) · default view (3D / Driver seat / 2D) · night colours (Auto / Day / Night) · auto-return to car after N s · ◎ returns to automatic zoom · closest zoom (18–25) · 3D buildings · keep the car on the road · radar mini-map · map text size |
| Trips | record trips automatically |
| Head unit | open automatically when the car starts · also on wake from standby · wait before opening · head-unit report · listen to MCU · camera check |
| Phone | CarPlay / phone app for the 📱 button |

**Reset** restores defaults (saved places and trips are kept).

---

## Head-unit tools

These exist to understand an unknown head unit. All of them only *read*; files are saved to
`PakMap/` on the USB stick (or internal storage if the stick is read-only).

- **Head-unit report** → `head-unit-report.txt`.
- **Camera check → Scan all** → `camera-scan/` (one JPEG + parameter list per camera id,
  `summary.txt` with vendor camera configs). Close the unit's own camera app first.
- **Listen to MCU** → `mcu-listen-<date>.txt`. Parked, foot on the brake: shift
  P → R → N → D slowly, tapping the matching mark each time; then lights and a steering button.

What we learned on the CA9001: the cabin camera is a USB webcam; rear/AV inputs go through the
video decoder used only by Coagent's camera app; `ttyS2` is the GPS chip and `ttyS5` the MCU
link (owned by Coagent's service, so only fragments can be sniffed); no CAN-bus app is installed.

---

## Building the app

> 🤖 AI agent: [prompt 4 — Build and sign the app](docs/AI_PROMPTS.md#4-build-and-sign-the-app).

### 1. Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | 17 | Android Studio's bundled JBR works (`C:\Program Files\Android\Android Studio\jbr`) |
| Android SDK | platform 37, build-tools | install with Android Studio or `sdkmanager` |
| Git | any | |
| Android Studio | optional | open the project folder; it syncs Gradle by itself |

No other installs: Gradle comes with the wrapper (`gradlew`), all libraries are pinned in
`gradle/libs.versions.toml` and downloaded on the first build.

### 2. Get the code

```bash
git clone https://github.com/Salman0x01/PakMap.git
cd PakMap
```

Create `local.properties` if Android Studio didn't (path to your SDK):

```properties
sdk.dir=C:/Users/you/AppData/Local/Android/Sdk
```

### 3. Build, test, check

```bash
./gradlew assembleDebug          # debug APK   → app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # 114 unit tests
./gradlew lintDebug              # lint (any API above Android 6 without a check fails)
```

On Windows use `gradlew.bat`. The debug app installs next to the release app
(package `pk.pakmap.debug`), handy for testing.

### 4. Release APK (for the car)

The release build is minified (R8) and must be **signed**. Create a key once, **outside** the
project folder, and keep a backup — every later update must be signed with the same key or
Android refuses to install it over the old one:

```bash
keytool -genkeypair -v -keystore C:/keys/pakmap-release.jks -storetype PKCS12 \
        -alias pakmap -keyalg RSA -keysize 3072 -validity 36500 -dname "CN=PakMap"
```

Then add a `keystore.properties` in the project root (git-ignored, never commit it):

```properties
storeFile=C:/keys/pakmap-release.jks
storePassword=...
keyAlias=pakmap
keyPassword=...
```

```bash
./gradlew assembleRelease        # → app/build/outputs/apk/release/app-release.apk (~1.9 MB)
```

### 5. Install

- **Head unit:** copy the APK to the USB stick and install it from the file manager
  ([Installing in the car](#installing-in-the-car)).
- **Phone / emulator over USB:** `adb install -r app/build/outputs/apk/release/app-release.apk`.

### 6. Emulator that behaves like the head unit (optional)

Create an AVD with Android 6.0 (API 23), 1024 × 600, 160 dpi, push the data with
`adb push <PakMap folder> /sdcard/PakMap`, then drive a real route:

```powershell
tools/emulator/drive-route.ps1 -From 71.5209,34.0479 -To 71.4785,34.1005 -SpeedKmh 40
```

---

## Building the maps

> 🤖 AI agent: [prompt 1 — complete data set for a country](docs/AI_PROMPTS.md#1-build-a-complete-offline-data-set-for-a-country),
> [prompt 2 — only 3D buildings](docs/AI_PROMPTS.md#2-build-only-the-3d-buildings-map-test-area-first),
> [prompt 3 — base map, search, routing](docs/AI_PROMPTS.md#3-build-only-the-base-map-search-and-routing),
> [prompt 7 — update to the latest maps](docs/AI_PROMPTS.md#7-update-the-data-to-the-latest-maps).

> 📦 **Pakistan:** you don't have to build anything — email
> [salman@xhack.io](mailto:salman@xhack.io) for the ready-made data set.

PakMap needs four data files, all built or downloaded on a PC. The full guide with every
option is in **[docs/MAPS.md](docs/MAPS.md)**; this is the whole process in short.

| File | What it gives | Size (Pakistan) | Time |
|---|---|---|---|
| `maps/pakistan.map` | roads, areas, places, labels (required) | ~190 MB | download |
| `maps/pakistan-buildings.map` | 3D buildings for the whole country | ~1.3 GB | ~90 min |
| `search/pakistan-search.db` | offline search (310,000 places, incl. Overture shops) | ~65 MB | minutes |
| `routing/segments4/*.rd5` | offline routing (13 tiles) | ~165 MB | download |

### Step 1 — Base map

Download the prebuilt Mapsforge map (OpenStreetMap data, refreshed regularly):

```
https://download.mapsforge.org/maps/v5/asia/pakistan.map
```

Or build the freshest version yourself from Geofabrik's daily extract with Osmosis and the
mapsforge map-writer plugin:

```
osmosis --read-pbf pakistan-latest.osm.pbf --mapfile-writer file=pakistan.map type=hd
```

### Step 2 — 3D buildings map

OpenStreetMap has very few buildings in Pakistan (355 vs ~43,000 actually around Warsak Road),
so PakMap builds an **overlay map of buildings** from **Overture Maps** (Google Open Buildings
+ Microsoft ML + Esri + OSM, merged by Overture; ODbL).

**a) Download the footprints** (Python + DuckDB; reads Overture's public cloud bucket, no account):

```bash
python -m venv .venv
.venv/Scripts/pip install duckdb                      # .venv/bin/pip on Linux/macOS
.venv/Scripts/python -I tools/buildings/fetch_overture.py \
    --release 2026-11-18.0 \
    --bbox 60.8,23.6,77.9,37.1 \
    --out data/raw/overture-pk/pakistan.csv.gz \
    --tiles-from data/raw/msbuildings                 # optional: keep only Pakistan's tiles
```

Pakistan: 61 million buildings, ~16 minutes. Use the newest `--release` from
https://docs.overturemaps.org/release-notes/.

**b) Build the overlay map** (needs ~16 GB RAM):

```bash
./gradlew :tools:buildings:run --args="--base data/out/pakistan.map \
    --footprints data/raw/overture-pk --out data/out/pakistan-buildings.map \
    --work data/work/buildings --threads 12"
```

It keeps 52.8 million buildings (1.3 GB, ~70 min): duplicates of OSM buildings, footprints on
the carriageway, inside fuel stations / car parks, or smaller than 15 m² are removed, so
roadside shops stay right at the road edge. **Try a small area first** — e.g.
`--bbox 71.40,33.98,71.60,34.16` (Warsak Road, ~1 min) — and check it in the app.

### Step 3 — Search index

OpenStreetMap has few shops in Pakistan, so the index also takes **Overture Maps places**
(shops, restaurants, clinics, …; duplicates of map POIs are skipped):

```bash
.venv/Scripts/python -I tools/places/fetch_overture_places.py --release 2026-11-18.0 \
    --bbox 60.8,23.6,77.9,37.1 --country PK --out data/raw/overture-places/pakistan-places.csv.gz
./gradlew :tools:search-index:run --args="data/out/pakistan.map data/out/search/pakistan-search.db \
    --places data/raw/overture-places/pakistan-places.csv.gz"
```

### Step 4 — Routing tiles

Download BRouter's weekly-updated tiles (5° × 5°, named by the south-west corner) from
`https://brouter.de/brouter/segments4/`. Pakistan needs:
`E60_N25 E60_N30 E60_N35 E65_N20 E65_N25 E65_N30 E65_N35 E70_N20 E70_N25 E70_N30 E70_N35 E75_N30 E75_N35`.

### Step 5 — Put it together

```
PakMap/maps/pakistan.map
PakMap/maps/pakistan-buildings.map
PakMap/search/pakistan-search.db
PakMap/routing/segments4/*.rd5
```

Copy that `PakMap` folder to the USB stick (FAT32/MBR) or the unit's internal storage.

### Map colours (themes)

The day and night themes — offline (`pakmap-theme.template.xml`) and online
(`online-theme.template.xml`, OpenMapTiles schema) — are generated from the same palettes so
they always match:

```powershell
tools/theme/build-themes.ps1                 # → feature/map/src/main/assets/themes/
./gradlew :tools:theme-check:test            # parses them with the map engine's real parser
```

### The built-in voice

The spoken speed warnings are short recorded clips in `app/src/main/assets/voice`, made once
on a PC with [Piper](https://github.com/OHF-Voice/piper1-gpl) and a public-domain-trained voice:

```bash
py -3.12 -m venv data/work/venv-piper                      # Piper needs Python 3.12 (no build for 3.15 yet)
data/work/venv-piper/Scripts/pip install piper-tts soundfile numpy scipy
# voice: en_US-ljspeech-high.onnx + .onnx.json from huggingface.co/rhasspy/piper-voices
data/work/venv-piper/Scripts/python -I tools/voice/make_voice_clips.py \
    --voice data/work/piper-voices/en_US-ljspeech-high.onnx --out app/src/main/assets/voice
```

Clips are 16 kHz mono PCM WAV (~2.9 MB in all), played through one shared alert track with no
decoder — old head-unit audio stacks stutter when each warning opens its own player. For
another language or voice, change the phrases in `make_voice_clips.py` and regenerate; unit
tests check that every speed limit the settings allow has a clip in the right format.

### The car images

The car and the cockpit are rendered from the 3D model with Blender (free):

```bash
blender -b --factory-startup -P tools/car/render_car_sprites.py -- --model scene.gltf --out art/car/render
blender -b --factory-startup -P tools/car/render_cockpit.py    -- --model scene.gltf --out art/car/render
powershell tools/car/pack-car-sprites.ps1
```

(The model source isn't in the repository — download "2019 Honda Civic Type R (FK8)" from
Sketchfab, CC-BY-4.0.)

---

## Other countries

> 🤖 AI agent: [prompt 1 — data set for your country](docs/AI_PROMPTS.md#1-build-a-complete-offline-data-set-for-a-country)
> and [prompt 6 — adapt PakMap to your country](docs/AI_PROMPTS.md#6-adapt-pakmap-to-my-country).

PakMap is not tied to Pakistan: any country (or several) works by swapping the data files.
**[docs/MAPS.md → Other countries](docs/MAPS.md#other-countries-do-it-yourself)** walks through
building a full data set for your own country and the few app defaults (speed limits, start
position) worth adjusting.

---

## Let an AI agent do it

PakMap's data pipeline has several tools and many options. If you use an AI coding agent that
can run commands on your computer (for example **Claude Code**), you don't have to learn them:
open the agent in the cloned PakMap folder and paste one of the prompts from
**[docs/AI_PROMPTS.md](docs/AI_PROMPTS.md)**. Each prompt tells the agent which docs to read,
the exact steps, how to verify the result, and the safety rules (never commit map data, never
format a disk without your confirmation, test a small area before a whole country).

| I want to… | Prompt |
|---|---|
| build all offline data for my country (map, 3D buildings, search, routing) | [1](docs/AI_PROMPTS.md#1-build-a-complete-offline-data-set-for-a-country) |
| build only the 3D buildings map | [2](docs/AI_PROMPTS.md#2-build-only-the-3d-buildings-map-test-area-first) |
| build only map, search and routing | [3](docs/AI_PROMPTS.md#3-build-only-the-base-map-search-and-routing) |
| build and sign the APK | [4](docs/AI_PROMPTS.md#4-build-and-sign-the-app) |
| prepare a USB stick for the car | [5](docs/AI_PROMPTS.md#5-prepare-a-usb-stick-for-the-head-unit) |
| adapt speed limits, start position, driving side to my country | [6](docs/AI_PROMPTS.md#6-adapt-pakmap-to-my-country) |
| update my data to the newest maps | [7](docs/AI_PROMPTS.md#7-update-the-data-to-the-latest-maps) |
| understand and fix a problem on my head unit | [8](docs/AI_PROMPTS.md#8-diagnose-a-problem-on-my-head-unit) |

Example (prompt 1, filled in for Bangladesh): copy the prompt, replace `[COUNTRY]` with
`Bangladesh` and `[CONTINENT]` with `asia`, paste it into the agent. It checks your machine,
downloads the map and routing tiles, builds the search index, test-builds 3D buildings for a
small area around Dhaka, then builds the whole country and tells you which folder to copy to
the USB stick.

## Project structure

```
app/                 Android app: drive screen, settings, head-unit tools, UI
core/location        GPS, fix processing, geodesy, sunrise/sunset
core/database        SQLite: trips, saved places
core/settings        all user settings (DriveSettings + SettingsStore)
core/storage         finds data on internal storage / SD / USB (vendor mounts too)
feature/map          VTM map, themes, car, cameras, road matching, speed limits, radar
feature/navigation   BRouter routing, route tracking, safe re-routing, voice
feature/search       offline search index, place types
feature/logbook      trip recording, trip meter
tools/               PC tools: search index, 3D buildings, map themes, car renders, emulator scripts
docs/                architecture, map data guide, credits, screenshots
```

More in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). Feature plan: [PLAN.md](PLAN.md).

---

## Testing

- **114 unit tests** for the logic that matters on the road: GPS processing (creeping, parked
  noise, stale or bursty timestamps), road matching and snapping, speed rules and warnings,
  calm zoom, motion smoothing (no stop-and-go), routing, tracking, re-routing, missed U-turns,
  search ranking, trip meter, serial recorder.
- **Emulator drives on real roads**: `tools/emulator/drive-route.ps1` feeds GPS along a real
  BRouter route at a set speed; `PakMapUi.psm1` taps UI elements. Use an AVD like the head
  unit (1024×600, 160 dpi, API 23).

## Privacy & security

- **Offline by default.** The internet permission is only used for the optional online map
  (Map source *Online*, or *Auto* with no offline map installed). Then the app downloads map
  tiles and the tile index from `tiles.openfreemap.org`; like any map server, it sees which
  map area is being viewed. Nothing else is sent: no analytics, accounts or tracking.
  With *Offline*, the app makes no network connections at all.
- Other permissions: location, storage, camera (camera check only).
- Your trips, places and settings stay on the head unit; backups are disabled.
- No secrets in the repository; release keys live outside it.

## Known limitations

- **CarPlay** can't be done in software (needs Apple's MFi chip): use a CarPlay USB adapter;
  PakMap's 📱 button opens its app. Android phones: Headunit Reloaded (Android Auto).
- 3D buildings come from satellite-derived data 1–3 years old, all drawn at one default height
  (almost no Pakistani building has height data). Shop names and fuel stations depend on
  OpenStreetMap.
- The cockpit view can't go fully level: the map engine stops just short of horizontal, and
  far away fades into haze.
- Rear/front cameras of the CA9001 aren't available to apps; engine data (RPM, fuel) isn't
  exposed (no CAN app).
- **Online map without the offline map file**: no radar mini-map, no road name / speed-limit
  sign and no road snapping (those read the offline `.map`); turn-by-turn still needs the
  routing tiles. Satellite imagery is not offered (no free, open source exists).

## Credits & licences

- **PakMap** — created by **Salman Khan** ([LinkedIn](https://www.linkedin.com/in/salman0x01/)).
- Map data © **OpenStreetMap** contributors (ODbL) · map files by **mapsforge.org**.
- 3D buildings: **Overture Maps Foundation** (ODbL), including Google Open Buildings,
  Microsoft Global ML Building Footprints and Esri Community Maps.
- Places: **Overture Maps Foundation** places (CDLA-Permissive-2.0, Apache-2.0 for Foursquare
  data, CC0) merged with OpenStreetMap.
- Online map: **OpenFreeMap** · © OpenMapTiles · © OpenStreetMap contributors.
- Routing: **BRouter** (MIT) with OpenStreetMap data.
- Map engine: **Mapsforge VTM** (LGPL-3.0).
- Built-in voice: generated with **Piper** (GPL-3.0) using the "en_US-ljspeech" voice, trained on
  the public-domain **LJ Speech** dataset.
- Car model: "2019 Honda Civic Type R (FK8)" by DisneyCars (sketchfab.com/supercarmodels),
  **CC-BY-4.0**, rendered to sprites and a cockpit image.

Details in [docs/CREDITS.md](docs/CREDITS.md).

## Licence

PakMap is free software: you can redistribute it and/or modify it under the terms of the
**GNU General Public License v3.0** as published by the Free Software Foundation — see
[LICENSE](LICENSE). In short: you may use, study, share and change it; if you distribute a
modified version, you must publish its source under the same licence. Map data and the car
model keep their own licences (ODbL, CC-BY-4.0) listed above.

## Contact

**Salman Khan** — creator of PakMap

- LinkedIn: [linkedin.com/in/salman0x01](https://www.linkedin.com/in/salman0x01/)
- Email: [salman@xhack.io](mailto:salman@xhack.io) — **email me for the Pakistan map data set** and I will send it.
- Issues and ideas: open an issue in this repository.

Questions, head-unit reports from other cars, or data sets for other countries are welcome.

