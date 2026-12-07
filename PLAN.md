# PakMap — Offline Car Navigator (Plan)

Target: Honda Civic 2021 (Pakistan) Android head unit
Android 6.0 · 1 GB RAM · 9 GB storage · no Play Store · fully offline

---

## 1. Ground rules (non-negotiable)

| Rule | What it means in practice |
|---|---|
| **Android 6 compatible** | `minSdk 23`. No API above 23 used without a version check. Tested against Android 6 behaviour. |
| **No Google dependency** | No Play Store, Play Services, Google Maps SDK, Firebase, Google TTS. Raw `LocationManager` GPS only. |
| **Offline-first** | Maps, routing, search, voice, logs all on the device. No account, no login. Internet is used **only** to sync newer maps/app versions (section 3H) — the app never needs it to work. |
| **Light** | Target < 150 MB RAM, APK ~15 MB, 30 fps cap, redraw only when position changes. |
| **Stable first** | Only proven, mature libraries. Every feature must survive: GPS loss, tunnels, panel power cut, app killed. |
| **Sideload install** | APK copied via USB/SD. Updates the same way. |

### Android 6 traps we will avoid
- `java.time` (API 26) → use core-library desugaring or `Calendar`.
- Notification channels (API 26) → guarded by version check.
- Runtime permission for location (new in API 23) → request properly on first start.
- Jetpack Compose → not used; classic Views (lighter, safer on old GPUs).
- OpenGL ES → only **ES 2.0** features (supported by virtually every Android 6 GPU).

---

## 2. Map & data sources (latest 2026 data)

All data comes from **OpenStreetMap (OSM)** — the same source behind Organic Maps, OsmAnd, and partly Sygic. It is edited daily, so we always get *current* data, not a fixed year.

| Data | Source | Freshness | Approx. size |
|---|---|---|---|
| Raw Pakistan map | Geofabrik `asia/pakistan-latest.osm.pbf` | Updated **daily** | ~200 MB download |
| Display map (`.map`) | Built on PC with mapsforge map-writer from the above (or prebuilt mapsforge Pakistan file) | Whenever we rebuild | ~250–350 MB |
| Routing data | BRouter segments (`.rd5`) covering Pakistan | Updated **weekly** from OSM | ~300–500 MB |
| Search index | Built on PC from the same OSM file (SQLite with place/road names) | Same as map | ~30–60 MB |
| Your pins | Local SQLite on the panel | Live | tiny |

**Map update process:**
- **Automatic (default):** when the panel has internet, the app syncs the latest files itself — see section 3H.
- **Manual fallback:** run one script on the PC → copy files to USB → app picks them up. Works with no internet at all.

### Libraries (all proven on Android 6)
- **Map rendering:** Mapsforge **VTM** — OpenGL ES 2.0, offline vector maps, rotation, tilt, 3D buildings, custom themes (for the GTA look). Runs on 1 GB devices.
- **Routing:** **BRouter** — fully offline routing engine already used on old Android phones (Locus, OsmAnd integration). Low memory, supports voice hints.
- **Storage:** SQLite (built into Android).
- **Voice:** pre-recorded audio clips bundled in the app (English + Urdu).

> Library versions are pinned and verified for `minSdk 23` during setup. If any newer version drops Android 6, we pin the last compatible one.

---

## 3. Feature list

Legend: ✅ core · ⭐ stable add-on · ⏳ later / optional

### A. Map & display
- ✅ Offline Pakistan map, smooth pan/zoom
- ✅ Heading-up (map rotates with car) and North-up modes
- ✅ 2D and tilted **3D** view, 3D buildings where mapped
- ✅ Day / night themes, auto-switch by sunrise/sunset (calculated offline)
- ⭐ **GTA-style theme**: dark map, neon route line, circular minimap mode
- ✅ Large, glanceable UI for a car screen (big buttons, high contrast)

### B. GPS & driving
- ✅ GPS position with smoothing and snap-to-road (no jumpy arrow)
- ✅ Speedometer (km/h) from GPS
- ✅ Current road name + road speed limit display
- ✅ Over-speed warning (beep + voice), adjustable tolerance (e.g. +5 km/h)
- ✅ GPS status indicator (satellites / signal lost)
- ⭐ Speed limits: OSM data first, fallback by road type
  (Motorway 120 · Highway 100 · Urban main 60–70 · City 40–50), user-correctable

### C. Navigation
- ✅ Search: places, roads, areas (offline, English names; Urdu where present in OSM)
- ✅ Route by tapping the map or from search
- ✅ Turn-by-turn instructions with voice
- ✅ Highlighted route (thick glowing line), next-turn arrow and distance
- ✅ Automatic re-route when you leave the route
- ✅ ETA, remaining distance, remaining time
- ✅ Waypoints / multi-stop route
- ✅ Saved places: Home, Work, favourites
- ⭐ Route options: fastest / shortest / avoid motorway (toll)
- ⭐ Lane hints where available in OSM

### D. Alerts (your own offline data)
- ✅ One-tap pins while driving: **Police**, **Speed camera**, **Signal**, **Speed breaker**, **Danger**
- ✅ Approach warning (e.g. 500 m / 200 m) with voice
- ✅ Edit / delete pins, export / import pins via USB (share with friends)
- ⭐ Preloaded from OSM: traffic signals, toll plazas, speed cameras, fuel stations
- ⭐ Speed breaker alerts (very useful in Pakistan) from OSM `traffic_calming` + your pins

### E. Trip logbook (TrackingWorld-style features, offline)
- ✅ Automatic trip recording (start/stop detected by movement)
- ✅ Trip history list: date, distance, duration, average / top speed
- ✅ Trip playback on the map with timeline
- ✅ Over-speed events marked on the trip
- ⭐ Reports: daily / monthly totals (km, drive time, idle time)
- ⭐ **Geofence zones** (Home, Office, etc.) with enter / exit alerts on screen
- ⭐ **Maintenance reminders** by km or date: oil change, filters, tuning, tyre rotation, token tax, insurance
- ⭐ GPS odometer (total km)
- ⭐ Export trips to USB (GPX / CSV)

### F. System & reliability
- ✅ Auto-start when panel boots (optional setting)
- ✅ Resume last route after power cut / restart
- ✅ Crash-safe storage (logs written in small batches, no corruption on power loss)
- ✅ Map/data files on internal storage or SD/USB
- ✅ Settings: units, voice on/off, alert distances, theme, volume ducking
- ⭐ Local crash log file (copy to USB if something goes wrong)

### H. Sync & auto-update (when internet is available)

**How it works**
1. A free **GitHub Actions** job runs weekly: downloads the newest Pakistan OSM data, builds the display map, search index and POI files, and publishes them to **GitHub Releases** with a small `manifest.json` (version, date, size, SHA-256 of each file). The same release also carries the newest app APK.
2. Routing files (`.rd5`) are fetched directly from the BRouter server (already rebuilt weekly).
3. On the panel, whenever internet connects (Wi-Fi or phone hotspot), the app quietly checks the manifest. If anything is newer, it downloads it in the background.

**What gets synced**
- ✅ Display map (latest OSM, rebuilt weekly)
- ✅ Routing data (only the tiles that changed)
- ✅ Search index + preloaded POIs (signals, toll plazas, cameras, speed breakers)
- ✅ Speed-limit defaults / fixes we ship
- ✅ **App update (new APK)** — downloaded automatically; Android 6 requires one tap on "Install" (no silent install without root)

**Safety rules (stability first)**
- ✅ **Never breaks a working map:** download to a temp folder → verify SHA-256 → swap only when the car is **parked / next app start**. Previous version kept for **rollback** if the new one fails to load.
- ✅ **Resumable downloads:** if the internet or power cuts, it continues from where it stopped (HTTP Range).
- ✅ **Storage check:** only starts if there is enough free space; old version deleted after the new one is confirmed working.
- ✅ **Data saver:** setting for *Wi-Fi only* / *Wi-Fi + hotspot* / *Ask first*, shows download size before big downloads. Default: download on any connection, but ask if > 100 MB on hotspot.
- ✅ **Never slows driving:** low-priority background download, paused during active navigation re-route calculation.
- ✅ Sync status screen: current map date, last check, "Check now" button, update history.
- ✅ Your own pins / trips / settings are **never overwritten** by sync.

**Android 6 compatibility for downloads**
- Android 6 does not trust some modern HTTPS certificates (e.g. Let's Encrypt's current root) — this is likely part of why your live maps broke. Fix: the app ships its **own up-to-date certificate bundle + modern TLS library (Conscrypt)** with OkHttp 3.12.x/4.x (both support Android 6). No dependency on the panel's outdated system certificates.
- No Google Play Services / Firebase / WorkManager-Play dependencies — plain Android `ConnectivityManager` + a background service.

**Optional later**
- ⏳ Backup / restore your pins, trips and settings to a file on USB (or cloud later if wanted).

### G. Not included (needs hardware or a server)
- ❌ Engine kill / immobilizer, panic button, theft recovery → keep your tracker service for this
- ❌ Live traffic → needs internet + paid data
- ⏳ Remote tracking from phone → only possible later if the panel has SIM / hotspot + small server

---

## 4. Build phases

| Phase | Delivers | Done when |
|---|---|---|
| **0. Setup** | JDK 17 + Android SDK on PC, project skeleton, map + routing data pipeline script | Empty app installs and opens on the panel |
| **1. MVP drive** | Map, GPS arrow, heading-up, speedometer, road name, over-speed alert, trip auto-record | Smooth 30 fps drive test, no crash in 1 hour |
| **2. Navigation** | Search, routing, turn-by-turn voice, re-route, waypoints, saved places | Navigate Home ↔ Work without help |
| **3. Alerts** | Police / camera / signal / breaker pins, approach warnings, OSM preloaded POIs, speed-limit fallback | Alerts fire correctly on a test route |
| **4. Logbook** | Trip history, playback, reports, geofence, maintenance reminders, USB export | A week of trips logged correctly |
| **5. Sync** | GitHub Actions weekly map build, manifest, in-app background sync, APK self-update, rollback | Panel on Wi-Fi updates map + app by itself, survives a mid-download power cut |
| **6. Polish** | GTA theme, 3D tilt, minimap, day/night auto, auto-start | Looks great, still < 150 MB RAM |

Each phase ends with an APK you install and test in the car before the next phase starts.

---

## 5. Open items
- Panel GPU/CPU model (check with CPU-Z or Settings → About when convenient — not blocking).
- Check if panel allows USB debugging (optional, speeds up testing).
- Voice language preference: English, Urdu, or both.
- A free GitHub account (needed in Phase 5 to host the weekly map builds and app updates).
