# Configuration reference

Everything in PakMap that can be configured, where it lives, its default and its allowed range.
Nothing important is hard-coded: driving behaviour is set in the app's **Settings**, data is
found by **folder layout**, and building/signing is set in **property files**.

- [1. In-app settings](#1-in-app-settings) — every row of the Settings screen
- [2. Map source: offline, online, automatic](#2-map-source-offline-online-automatic)
- [3. Data folders (USB stick / SD card / internal storage)](#3-data-folders)
- [4. Files the app writes](#4-files-the-app-writes)
- [5. App state that is not a setting](#5-app-state-that-is-not-a-setting)
- [6. Build configuration](#6-build-configuration)
- [7. Data tools (PC)](#7-data-tools-pc)
- [8. Map colours and place types](#8-map-colours-and-place-types)
- [9. Tuning constants in code](#9-tuning-constants-in-code)

---

## 1. In-app settings

Open **⚙ Settings**. Settings are grouped in tabs (left rail); each change is saved at once and
applied when you return to the map. **Reset** (top right) restores every default; saved places,
trips and Trip A are kept.

Values are range-checked when loaded, so a damaged preference can never break driving logic:
an out-of-range value falls back to the default. Stored in the app's SharedPreferences file
`pakmap_settings` (key shown in *Key*).

### Speed alerts

| Setting | Default | Range / options | Key | Effect |
|---|---|---|---|---|
| Warn when over the speed limit | ON | on / off | `overspeed_alert` | Red frame, beeps and voice when too fast |
| Warn only above limit by | 5 km/h | 0–30 | `overspeed_tolerance` | Grace margin before warning |
| Warning beep | ON | on / off | `overspeed_beep` | Beeps while too fast |
| Beep every (up to 10 km/h over) | 10 s | 1–60 | `beep_slow` | Beep interval, slightly over |
| Beep every (10–20 km/h over) | 5 s | 1–60 | `beep_mid` | Beep interval, clearly over |
| Beep every (more than 20 km/h over) | 2 s | 1–60 | `beep_fast` | Beep interval, far over |
| Spoken warning | ON | on / off | `overspeed_voice` | "Speed limit 70. Slow down!" |
| Say "Slow down" every | 5 s | 3–60 | `voice_repeat` | Voice repeat interval |
| Use PakMap's own voice | ON | on / off | `built_in_voice` | Speak the warning with PakMap's recorded voice (works on head units without a text-to-speech engine). Off: the unit's own text-to-speech, which falls back to beeps if the unit has none |
| Lower music while the voice speaks | OFF | on / off | `duck_music` | Asks the unit to lower radio/music during the voice. Off by default: on many head units this switches the amplifier and clicks |

All warning sounds (beeps and voice) play through **one** audio track, strictly one at a
time — a beep that comes while the voice speaks is skipped — and the track closes after 30 s
of quiet. Old head-unit audio stacks stutter ("tttt") and stall when every beep opens its own
player, which earlier versions did.
| Use signed limits from the map | ON | on / off | `prefer_map_limits` | OSM `maxspeed` first, else the defaults below |

### Speed limits (defaults per road type, km/h, used when the map has no signed limit)

All: range 10–160, step 5. Keys `limit_<name>`.

| Road type | Default | Key |
|---|---|---|
| Motorway (M-1, M-2…) | 120 | `limit_motorway` |
| National highway (N-5…) | 80 | `limit_highway` |
| Motorway / highway ramps | 60 | `limit_ramp` |
| Main city roads | 70 | `limit_primary` |
| Secondary roads | 60 | `limit_secondary` |
| Local roads | 50 | `limit_local` |
| Residential streets | 40 | `limit_residential` |
| Service roads | 30 | `limit_service` |
| Living streets | 20 | `limit_living` |

### Navigation

| Setting | Default | Key | Effect |
|---|---|---|---|
| Voice guidance | ON | `voice_guidance` | Spoken turn instructions (beeps if the unit has no text-to-speech) |
| Re-route automatically | ON | `auto_reroute` | New route after leaving the route or a missed turn / U-turn |
| Avoid toll roads | OFF | `avoid_tolls` | Routing preference |
| Avoid motorways | OFF | `avoid_motorways` | Routing preference |

### Map

| Setting | Default | Range / options | Key | Effect |
|---|---|---|---|---|
| Map source | Auto | Auto / Offline / Online | `map_source` | See [section 2](#2-map-source-offline-online-automatic). Changing it reloads the map |
| Online map storage | 500 MB | 100–2000 (step 100) | `online_cache_mb` | Disk cache for downloaded map tiles; oldest dropped first. Hidden when Map source is Offline |
| Default view | 3D | 3D / Driver seat / 2D | `map_view` | Camera at start (the map button cycles them) |
| Night colours | Auto | Auto / Day / Night | `night_mode` | Auto switches at sunset/sunrise for your position |
| Return to car view after | 8 s | 0–60 (0 = off) | `auto_recenter` | After panning, follow the car again when untouched this long while driving |
| ◎ returns to automatic zoom | ON | on / off | `recenter_auto_zoom` | ON: ◎ goes back to the speed-based zoom (readout "1× AUTO"). OFF: ◎ keeps your zoom. The ◎ button shows the current zoom ("2×") whenever it is not the automatic one |
| Closest zoom | 23 | 18–25 | `max_zoom` | How far + / pinch zoom in (any mode). 21 ≈ a few houses, 22 ≈ one building, 23 ≈ part of a roof; 24–25 show only a few metres of ground |
| 3D buildings | ON | on / off | `buildings_3d` | Extruded buildings (offline overlay and online) |
| Keep the car on the road | ON | on / off | `snap_to_road` | Draws the car on the matched road (corrects 10–40 m GPS drift); needs the offline map |
| Radar mini-map | ON | on / off | `show_minimap` | GTA-style radar; needs the offline map file |
| Map text size | Normal | Normal / Large / X-Large | `text_size` | Label size; applied by reloading the map |

### Trips

| Setting | Default | Key | Effect |
|---|---|---|---|
| Record trips automatically | ON | `record_trips` | Logbook of drives (distance, speed, overspeed) |

### Head unit

| Setting | Default | Range / options | Key | Effect |
|---|---|---|---|---|
| Open PakMap automatically when the car starts | ON | on / off | `auto_start` | Opens the map after the head unit boots — no need to press the navigation button |
| Also when the head unit wakes from standby | ON | on / off | `auto_start_wake` | Many units sleep instead of rebooting when the ignition goes off; this opens the map when the screen comes back on (it also brings PakMap forward after any screen wake) |
| Wait before opening | 4 s | 0–30 | `auto_start_delay` | Lets the unit's own start-up apps (Bluetooth, launcher) open first so they don't cover the map |

How it works: a receiver listens for Android's boot signal (`BOOT_COMPLETED`, plus the vendor
`QUICKBOOT_POWERON` variants) and the screen-unlocked signal (`USER_PRESENT`), then sets a
one-shot alarm for the delay — nothing keeps running in the background. Both signals arriving
together at boot open the map once. PakMap must have been opened once after installing
(Android does not start apps that were never opened).

Tools (not settings): **Head-unit report**, **Listen to MCU** (3-minute serial capture with
gear/lights/button marks) and **Camera check**. See the README section *Head-unit tools*.

### Phone

| Setting | Default | Key | Effect |
|---|---|---|---|
| CarPlay / phone app | None | `phone_app` | App opened by the 📱 button (e.g. a CarPlay adapter's app) |

The place types highlighted from the ⛽ Places panel are also remembered (`highlighted_places`).

---

## 2. Map source: offline, online, automatic

| Map source | Offline map installed | No offline map |
|---|---|---|
| **Auto** (default) | Offline map | **Online map, downloaded automatically** |
| **Offline** | Offline map | "Offline map not found" message; never uses the internet |
| **Online** | Online map (+ offline 3D buildings on top) | Online map |

**Online map:** [OpenFreeMap](https://openfreemap.org) vector tiles (OpenStreetMap data,
refreshed about weekly; free, no account or API key). Drawn with the same day/night palettes
as the offline map, with 3D buildings.

How it loads:
1. On first use the app asks `https://tiles.openfreemap.org/planet` for the current tile
   address (TileJSON) and remembers it (see [section 5](#5-app-state-that-is-not-a-setting)).
2. Next starts open the map **at once** with the remembered address while a newer one is
   checked in the background; newer map data switches in without a restart.
3. Tiles are cached on disk (`<app cache>/online-tiles`, size = *Online map storage*). Areas
   already seen work **without internet**; when the cache is full the oldest tiles go first.
4. No internet and nothing remembered: the offline map if installed (with a short notice),
   else a message asking to connect Wi-Fi (e.g. the phone's hotspot) and reopen PakMap.
   Reopening or returning to the app retries.

What still needs files on the stick even in online mode:

| Feature | Needs |
|---|---|
| Search, Places panel | `PakMap/search/*.db` |
| Turn-by-turn navigation | `PakMap/routing/segments4/*.rd5` |
| Radar, road name + speed-limit sign, keep-on-road, road names in voice guidance | `PakMap/maps/<country>.map` |
| Dense 3D buildings in Pakistan | `PakMap/maps/*-buildings.map` (online data has few buildings there) |

Privacy: with Offline the app opens no network connections. Online, only map tiles and the
tile index are downloaded from `tiles.openfreemap.org`; like any map server it sees which
area is viewed. Nothing else is sent. User-Agent: `PakMap/<version> (Android <release>)`.

---

## 3. Data folders

PakMap looks for a folder named **`PakMap`** (case-insensitive — FAT32 sticks often show
`PAKMAP`) in all of these, and uses what it finds:

1. the app's own folder on each storage volume (`…/Android/data/pk.pakmap/files` → `PakMap`
   next to it on the same volume);
2. internal storage (`/sdcard/PakMap`);
3. every mounted volume under `/storage`, `/mnt`, `/mnt/media_rw` — e.g. `/storage/udisk`,
   `/storage/udiskh1` (Faurecia-Coagent), `/mnt/usbhost1`, `/mnt/extsd`.

| Path inside `PakMap/` | Kind | Rule when several exist |
|---|---|---|
| `maps/*.map` (not `*-buildings.map`) | Base map | Newest file wins |
| `maps/*-buildings.map` | 3D buildings overlay, drawn from zoom 14 | All are loaded (newest copy of each name) — don't keep two copies of the same area |
| `search/*.db` | Search index | Newest file wins |
| `routing/segments4/*.rd5` | Routing tiles | The folder with the most tiles wins (BRouter needs them together) |

File names are free as long as the folder and extension are right. FAT32 cannot hold files over
4 GB: split very large building overlays by region.

---

## 4. Files the app writes

Written to the first writable `PakMap` folder, preferring the USB stick (a test write decides,
because some head units mount sticks read-only); otherwise internal storage.

| File | Written by |
|---|---|
| `head-unit-report.txt` | Settings → Head unit → Head-unit report → Save |
| `camera-scan/summary.txt`, `camera-scan/camera<N>-params.txt` | Camera check → Scan all |
| `mcu-listen-<date>-<time>.txt` | Listen to MCU — written live, to the stick **and** internal storage (once if both are the same file) |

The trip logbook, saved places and settings stay in the app's private storage (backups
disabled).

---

## 5. App state that is not a setting

SharedPreferences file `pakmap` (not touched by Reset):

| Key | Meaning |
|---|---|
| `last_lat`, `last_lon` | Last position — the map opens there (first install: Lahore, `Prefs.DEFAULT_LAT/LON`) |
| `last_heading` | Direction the car last pointed, so the map faces the right way at once |
| `online_tile_url` | Last known online tile address (`https://…/{z}/{x}/{y}.pbf`) |

Also: `pakmap_trip_meter` (Trip A and the current drive), the Room database (trips, saved
places).

---

## 6. Build configuration

| File | Purpose | In git? |
|---|---|---|
| `local.properties` | `sdk.dir=` path of the Android SDK | No |
| `keystore.properties` | Release signing: `storeFile`, `storePassword`, `keyAlias`, `keyPassword` (key file outside the repo) | **No — never commit** |
| `gradle/libs.versions.toml` | Every dependency version (rule: must support Android 6 / API 23, no Google Play Services) | Yes |
| `app/build.gradle.kts` | `applicationId` `pk.pakmap`, `versionCode`, `versionName`; debug builds get `.debug` | Yes |
| `app/proguard-rules.pro` | R8 keep rules (VTM, BRouter, vector-tile decoding, protobuf, JTS) | Yes |
| `build-logic/` | Convention plugins: minSdk 23, Java/Kotlin targets, VTM native libraries | Yes |

Without `keystore.properties`, `assembleRelease` produces an unsigned APK. Commands are in the
README, *Building the app*.

---

## 7. Data tools (PC)

| Tool | Options | Defaults |
|---|---|---|
| `tools/buildings/fetch_overture.py` | `--release` (Overture release), `--bbox minLon,minLat,maxLon,maxLat`, `--out`, `--tiles-from` (folder of `<quadkey>.csv.gz` names limiting the area) | — |
| `:tools:buildings:run` | `--base`, `--footprints`, `--out`, `--work`, `--threads`, `--limit-files` | threads 8, work next to `--out`; JVM `-Xmx16g` in `tools/buildings/build.gradle.kts` |
| `tools/places/fetch_overture_places.py` | `--release`, `--bbox`, `--out`, `--country` (ISO code, e.g. `PK`), `--min-confidence` | min confidence 0.5 |
| `:tools:search-index:run` | `<map> <db> [--places <csv.gz>]`, or `--probe <map> <lat> <lon>` | JVM `-Xmx2g` |
| `tools/theme/build-themes.ps1` | `-OutDir` | `feature/map/src/main/assets/themes` |
| `tools/voice/make_voice_clips.py` | `--voice <piper .onnx>`, `--out` | writes `app/src/main/assets/voice/speed_limit_<N>.wav` (16 kHz mono PCM) for 10–160 km/h |

Run the Python tools with `python -I` from a venv with `duckdb`. Details: [MAPS.md](MAPS.md).

---

## 8. Map colours and place types

- **Palettes:** `$day` and `$night` in `tools/theme/build-themes.ps1` — one place for every
  colour. They fill both `pakmap-theme.template.xml` (offline, Mapsforge tags) and
  `online-theme.template.xml` (online, OpenMapTiles schema), so offline and online always look
  the same. Run the script after a change; `:tools:theme-check:test` parses the result.
- **Place types** (Places panel chips): the `$places` table in the same script (OSM tags, icon,
  zoom) **and** `feature/search/.../PoiFilter.kt` (label, search-index categories). A unit test
  fails if their ids differ. Badge glyph/colour: `app/.../ui/PlaceBadges.kt`.

---

## 9. Tuning constants in code

Named constants for behaviour that rarely needs changing (change, then rebuild):

| Constant | Where | Value | Meaning |
|---|---|---|---|
| `NEARBY_RADII_KM`, `NEARBY_MIN_RESULTS` | `SearchRepository` | 3/10/30/100 km, 15 | Places search widens until it has enough |
| `MAX_RESULTS` | `SearchRepository` | 60 | Results per search |
| `OVERVIEW_PLACES` | `DriveActivity` | 5 | Nearest places framed when a type is picked |
| `NEARBY_REFRESH_M` | `DriveActivity` | 1000 m | Driving distance before place badges refresh |
| `ZOOM_BADGE_MS` | `DriveActivity` | 2 s | Zoom readout visible time |
| `GPS_LOST_MS` | `DriveActivity` | 5 s | No fix this long → "GPS lost" |
| `MAX_ZOOM`, `MAX_TILT` | `MapController` | 25, 88° | Engine ceiling for the *Closest zoom* setting; tilt limit |
| `BUILDINGS_MIN_ZOOM`, `OVERLAY_MIN_ZOOM` | `MapController` | 15, 14 | 3D buildings / overlay maps appear from these zooms |
| `CONNECT_TIMEOUT_S`, `READ_TIMEOUT_S` | `OnlineMapClient` | 10 s, 20 s | Online map network timeouts |
| `DURATION_MS` | `McuListenActivity` | 3 min | MCU listen recording length |
| `PEAK`, `LENGTH_SCALE`, `SAMPLE_RATE` | `tools/voice/make_voice_clips.py` | 0.9, 1.08, 16 kHz | Built-in voice loudness, pace and format (must match `AlertAudio.SAMPLE_RATE`) |
| `BEEP_HZ`, `BEEP_MS`, `IDLE_RELEASE_MS` | `AlertAudio` | 1000 Hz, 130 ms ×2, 30 s | Beep sound; when the alert track is closed |
| `DEFAULT_LAT`, `DEFAULT_LON` | `Prefs` | Lahore | Map position before the first GPS fix |
