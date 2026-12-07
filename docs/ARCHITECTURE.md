# PakMap — Architecture & Project Structure

Goals: **safe, secure, clean, easy to maintain**, runs on Android 6 (API 23) with 1 GB RAM.

## Folder layout

```
pakmap/
├── app/                      # Thin shell: Activity, navigation between screens, DI wiring
├── core/                     # Shared building blocks (no UI)
│   ├── location/             #   GPS (raw LocationManager), fix processing, geodesy, sunrise/sunset
│   ├── database/             #   SQLite: trips, saved places (Home/Work)
│   ├── settings/             #   DriveSettings model + SettingsStore (every tunable value)
│   ├── storage/              #   finds offline data on internal storage / SD / USB (PakMap/...)
│   └── network/              #   (Phase 5) OkHttp + bundled CA certs + Conscrypt (sync only)
├── feature/                  # One module per user-facing feature
│   ├── map/                  #   VTM map, PakMap themes, car sprites, follow camera, road lookup
│   ├── navigation/           #   BRouter routing, route tracking, re-route, voice prompts
│   ├── search/               #   offline place search (FTS4 index), place-type filters
│   ├── alerts/               #   (Phase 3) police / camera / signal / breaker pins & warnings
│   ├── logbook/              #   trips (recording now; playback/reports in Phase 4)
│   └── sync/                 #   (Phase 5) manifest check, verified downloads, APK update
├── build-logic/              # Gradle convention plugins: shared SDK levels (minSdk 23), lint, VTM natives
├── tools/                    # PC-side tools
│   ├── search-index/         #   builds pakistan-search.db from the .map file (Java)
│   ├── theme/                #   map theme template + palettes + place table → generated themes
│   ├── theme-check/          #   test: generated themes parse with VTM's real parser
│   ├── car/                  #   Blender render of the 3D car model → sprites
│   ├── icons/                #   launcher icons
│   └── emulator/             #   drive simulation on real road routes, UI test helpers
├── docs/                     # This file, decisions, release notes
├── gradle/libs.versions.toml # ALL dependency versions in one place
└── PLAN.md                   # Feature plan & phases
```

Modules are created **when a phase needs them** — no empty placeholder modules.

## Dependency rules
- `app` → `feature:*` → `core:*`. Never the other way round.
- `feature` modules never depend on each other; they talk through `core` interfaces.
- Every library: supports **minSdk 23**, no Google Play Services / Firebase, pinned in `libs.versions.toml`.

## Security rules
- No secrets in the repo: release signing keys live in git-ignored `keystore.properties` + `.jks`.
- `allowBackup=false`; only the launcher Activity is `exported`.
- Network used **only** by `feature:sync`, HTTPS only, every download verified by **SHA-256** from a signed/pinned manifest before use.
- APK updates must be signed with the same release key (Android enforces this).
- Release builds: R8 minify + resource shrink.
- No analytics, no tracking, no account; user data never leaves the device.

## Code rules
- Kotlin, classic Android Views (no Compose — too heavy for the head unit).
- Lint `NewApi` is an **error**: any call above API 23 without a version check fails the build.
- Small classes, one responsibility each; no logic in Activities beyond wiring.
- Unit tests for pure logic (routing helpers, speed-limit rules, trip detection, checksum verification).
- Crash-safe writes: SQLite transactions, temp-file + atomic rename for downloaded data.

## Build
```
gradlew.bat assembleDebug      # debug APK -> app/build/outputs/apk/debug/
gradlew.bat lint test          # checks
gradlew.bat assembleRelease    # signed release APK (needs keystore.properties)
```
