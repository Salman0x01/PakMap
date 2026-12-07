# PakMap

**A fully offline, lightweight car navigator for old Android head units** — built for a
Honda Civic 2021 (Pakistan) infotainment unit running **Android 6, 750 MB RAM, no Play Store,
no internet**. 3D map with buildings, GTA-style chase camera, a driver's-seat view, voice
guidance, speed-limit warnings, offline search and routing for all of Pakistan.

Everything runs on the head unit itself. No account, no Google services, no tracking.

> Status: private preview. It will be published as open source once it is ready. Data and
> components are open (OpenStreetMap, Overture Maps, BRouter, Mapsforge VTM) — see
> [Credits & licences](#credits--licences).

![Driving with the radar mini-map](docs/screenshots/drive-2d-radar.png)

---

## Contents

- [Screenshots](#screenshots)
- [Capabilities](#capabilities)
- [Requirements](#requirements)
- [Installing in the car](#installing-in-the-car)
- [Using PakMap](#using-pakmap)
- [Settings](#settings)
- [Head-unit tools](#head-unit-tools)
- [Building from source](#building-from-source)
- [Map data](#map-data) · [Other countries](#other-countries)
- [Project structure](#project-structure)
- [Testing](#testing)
- [Privacy & security](#privacy--security)
- [Known limitations](#known-limitations)
- [Credits & licences](#credits--licences)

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
  themes with calm, eye-friendly colours; **auto night** from sunrise/sunset at your position.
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
  in calm steps so the 3D map isn't re-rendered constantly.
- **Recenter** — always-visible button; after panning, the map also returns to the car by
  itself while driving (time configurable).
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
- Tolerance setting (warn only above the limit by N km/h); sound never freezes the screen.

### Search & places
- **Offline search** of 149,000 places: cities, towns, villages, areas, roads, shops,
  restaurants, banks, hospitals, mosques… **nearest first, then further**; a city name typed
  exactly still shows the city first. Coordinates (`33.71, 73.06`) work too.
- **Places panel** — tap types (Fuel, Food, Hotels, Hospitals, Pharmacy, ATM/Bank, Police,
  Mosques, Parking, Car service, Markets): they are highlighted on the map, shown as tappable
  badges, and listed nearest first; tap one to drive there.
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
| Internet | Not needed |

Tested target: **Faurecia-Coagent CA9001-WL** (Allwinner T3, Android 6.0.1) in a Honda Civic 2021.

---

## Installing in the car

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
   │   └── pakistan-search.db        (~26 MB)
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

Updating: install a newer APK over the old one (same signing key) — settings, Trip A and saved
places are kept.

---

## Using PakMap

| Control | Where | What it does |
|---|---|---|
| 🔍 | top right | Search places; Home / Work |
| ⛽ | top right | Places panel (types to highlight, nearest list) |
| ⚙ | top right | Settings |
| ◎ | right column | Back to the car (dimmed when already following; tap resets zoom) |
| + / − | right column | Zoom (while following, sets the follow zoom) |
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

Every value is configurable; nothing important is hard-coded.

| Section | Settings |
|---|---|
| Speed alerts | warn on/off · tolerance (km/h) · beep on/off · beep interval up to 10 / 10–20 / over 20 km/h over · spoken warning on/off · voice interval · use signed limits from the map |
| Default speed limits | motorway · national highway · ramps · main roads · secondary · local · residential · service · living streets |
| Navigation | voice guidance · re-route automatically · avoid tolls · avoid motorways |
| Map | default view (3D / Driver seat / 2D) · night colours (Auto / Day / Night) · auto-return to car after N s · 3D buildings · keep the car on the road · radar mini-map · map text size |
| Trips | record trips automatically |
| Head unit | head-unit report · listen to MCU |
| Cameras | camera check |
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

## Building from source

Requirements: **JDK 17** (Android Studio's bundled JBR works), Android SDK (compile SDK 37),
Windows / Linux / macOS.

```bash
./gradlew assembleDebug          # debug APK  → app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # unit tests (114)
./gradlew lintDebug              # lint — NewApi above API 23 is an error
./gradlew assembleRelease        # signed release APK (needs keystore.properties)
```

Release signing: create a keystore **outside the repository** and a git-ignored
`keystore.properties` in the project root:

```properties
storeFile=C:/path/outside/repo/pakmap-release.jks
storePassword=...
keyAlias=pakmap
keyPassword=...
```

Keep the keystore backed up: every future update must be signed with the same key.

---

## Map data

PakMap needs four kinds of offline data. Full step-by-step instructions, including tool
commands and sizes, are in **[docs/MAPS.md](docs/MAPS.md)**. In short:

| File | Source | How |
|---|---|---|
| `maps/<country>.map` | Mapsforge prebuilt map (OpenStreetMap) | download from `download.mapsforge.org/maps/v5/…` |
| `maps/<country>-buildings.map` | Overture Maps buildings | `tools/buildings/fetch_overture.py` + `:tools:buildings:run` |
| `search/<country>-search.db` | built from the `.map` | `:tools:search-index:run` |
| `routing/segments4/*.rd5` | BRouter routing tiles (OSM, weekly) | download from `brouter.de/brouter/segments4/` |

## Other countries

PakMap is not tied to Pakistan: any country (or several) works by swapping the data files.
**[docs/MAPS.md → Other countries](docs/MAPS.md#other-countries-do-it-yourself)** walks through
building a full data set for your own country and the few app defaults (speed limits, start
position) worth adjusting.

---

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

- The app does **not request internet access at all** (permissions: location, storage, camera
  for the camera check); no analytics, accounts or tracking.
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

## Credits & licences

- Map data © **OpenStreetMap** contributors (ODbL) · map files by **mapsforge.org**.
- 3D buildings: **Overture Maps Foundation** (ODbL), including Google Open Buildings,
  Microsoft Global ML Building Footprints and Esri Community Maps.
- Routing: **BRouter** (MIT) with OpenStreetMap data.
- Map engine: **Mapsforge VTM** (LGPL-3.0).
- Car model: "2019 Honda Civic Type R (FK8)" by DisneyCars (sketchfab.com/supercarmodels),
  **CC-BY-4.0**, rendered to sprites and a cockpit image.

Details in [docs/CREDITS.md](docs/CREDITS.md). PakMap's own licence will be chosen before the
public release.
