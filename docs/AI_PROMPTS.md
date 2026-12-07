# AI agent prompts

Ready-to-paste prompts for an AI coding agent that can run commands on your computer
(for example **Claude Code**, or any similar agent with terminal access). Open the agent **in
the PakMap project folder**, copy one prompt, replace the `[PLACEHOLDERS]`, paste it, and let
it work. Each prompt tells the agent what to read first, what to do, how to check the result,
and what it must never do — so it can do the job end to end and report back.

Tips:
- Run the agent in a terminal opened at the root of the cloned PakMap repository.
- The data jobs download and write several GB: keep 20 GB free (100 GB for big countries).
- Read what the agent says before approving anything that formats a disk or deletes files.
- If a step fails, paste the error back to the agent: the prompts ask it to fix and retry.

---

## Contents

1. [Build a complete offline data set for a country](#1-build-a-complete-offline-data-set-for-a-country)
2. [Build only the 3D buildings map (test area first)](#2-build-only-the-3d-buildings-map-test-area-first)
3. [Build only the base map, search and routing](#3-build-only-the-base-map-search-and-routing)
4. [Build and sign the app](#4-build-and-sign-the-app)
5. [Prepare a USB stick for the head unit](#5-prepare-a-usb-stick-for-the-head-unit)
6. [Adapt PakMap to my country](#6-adapt-pakmap-to-my-country)
7. [Update the data to the latest maps](#7-update-the-data-to-the-latest-maps)
8. [Diagnose a problem on my head unit](#8-diagnose-a-problem-on-my-head-unit)

---

## 1. Build a complete offline data set for a country

Fill in: `[COUNTRY]` (e.g. Bangladesh), `[CONTINENT]` as used by Mapsforge (asia, europe,
africa, north-america, south-america, australia-oceania, central-america).

```text
You are working in the PakMap repository (an offline Android car navigator, GPL-3.0).
Goal: build a complete offline data set for [COUNTRY] so PakMap can show the map with 3D
buildings, search places and route offline.

First read README.md (sections "Building the maps" and "Installing in the car") and
docs/MAPS.md completely. Follow them; they are the source of truth.

Produce this folder (names must match exactly; the country name can replace "pakistan"):
  data/out/[country]/PakMap/maps/[country].map
  data/out/[country]/PakMap/maps/[country]-buildings.map
  data/out/[country]/PakMap/search/[country]-search.db
  data/out/[country]/PakMap/routing/segments4/*.rd5

Steps:
1. Check prerequisites: JDK 17 (JAVA_HOME), Python 3, free disk space (need ~20 GB, more for
   large countries) and RAM (the buildings tool uses -Xmx16g; lower it in
   tools/buildings/build.gradle.kts if this machine has less, and tell me). Report what you found.
2. Base map: download https://download.mapsforge.org/maps/v5/[CONTINENT]/[country].map
   (browse the folder if the exact name differs). Resume interrupted downloads (curl -C -).
3. Bounding box: determine [COUNTRY]'s bounding box (minLon,minLat,maxLon,maxLat), e.g. from
   the base map header or a reliable source. Show it to me.
4. Routing: compute every 5x5-degree BRouter tile overlapping the bounding box
   (name = E/W{floor(lon/5)*5}_N/S{floor(lat/5)*5}, e.g. E70_N30) and download each from
   https://brouter.de/brouter/segments4/<tile>.rd5. Verify each file is non-empty.
5. Search index (docs/MAPS.md step 3): first download Overture places with
   tools/places/fetch_overture_places.py (LATEST release, the bounding box, --country <ISO code>),
   then ./gradlew :tools:search-index:run --args="<map> <db> --places <places.csv.gz>"
   (gradlew.bat on Windows). Report the "... added, ... already in the map" line.
6. 3D buildings:
   a. Create a Python venv, install duckdb, and run tools/buildings/fetch_overture.py with the
      LATEST Overture release (check https://docs.overturemaps.org/release-notes/) and the
      bounding box. If you can get Microsoft's zoom-9 quadkeys for [COUNTRY] from
      https://minedbuildings.z5.web.core.windows.net/global-buildings/dataset-links.csv,
      create empty files named <quadkey>.csv.gz in a folder and pass it as --tiles-from so
      neighbouring countries are excluded.
   b. FIRST run the whole buildings pipeline on a small test box (about 0.2 x 0.2 degrees
      around the capital) and report the counts printed by the tool.
   c. Then run it for the whole country with :tools:buildings:run (see docs/MAPS.md).
      If the result is over 3.9 GB, split the country into regions (one -buildings.map per
      region) because FAT32 USB sticks cannot hold files over 4 GB.
7. Verify: list every output file with its size; check the .map files open (the buildings
   tool and search-index tool already read the base map; a zero-byte or tiny file means
   failure). Summarise: places in the search index, buildings kept, routing tiles, total size.

Rules:
- Long steps (buildings) can take hours: run them in the background and keep me updated.
- Never commit anything under data/ (it is git-ignored) and never delete files outside data/.
- Do not change app code for this job.
- If something fails, read the error, fix the cause and retry; tell me what you changed.
At the end, tell me exactly which folder to copy to the USB stick.
```

---

## 2. Build only the 3D buildings map (test area first)

```text
You are in the PakMap repository. Goal: build a 3D buildings overlay map for
[AREA NAME, e.g. "Dhaka city" or "all of Bangladesh"] from Overture Maps.

Read docs/MAPS.md section "3D buildings" and README.md "Step 2 — 3D buildings map" first.
The base map is at [PATH TO <country>.map]. Bounding box: [minLon,minLat,maxLon,maxLat]
(if I left this blank, work it out for the area and show it to me first).

1. Set up a Python venv with duckdb (python -I to run the tool).
2. Find the latest Overture release name (https://docs.overturemaps.org/release-notes/).
3. Run tools/buildings/fetch_overture.py for the bounding box into data/raw/overture-<area>/.
4. Run ./gradlew :tools:buildings:run with --base, --footprints, --out
   data/out/<area>-buildings.map, --work data/work/buildings-<area>, --threads (CPU cores).
   It needs about 16 GB RAM for a whole country; for smaller machines lower -Xmx in
   tools/buildings/build.gradle.kts and say so.
5. Report the "Footprints: ... read, ... kept ..." line and the output file size.
The output name MUST end in "-buildings.map" (that is how the app recognises an overlay).
Never commit data/ files.
```

---

## 3. Build only the base map, search and routing

```text
You are in the PakMap repository. Goal: the minimum offline data for [COUNTRY] — base map,
search index and routing tiles — without 3D buildings.

Read docs/MAPS.md steps 1, 3, 4 and 5 first, then:
1. Download the Mapsforge map for [COUNTRY] (download.mapsforge.org/maps/v5/...).
2. Build the search index with :tools:search-index:run, merging Overture places
   (tools/places/fetch_overture_places.py with the latest release, the bounding box and
   --country; needs a Python venv with duckdb) via --places.
3. Download all BRouter segments4 tiles covering [COUNTRY]'s bounding box.
4. Arrange them as PakMap/maps, PakMap/search, PakMap/routing/segments4 under
   data/out/[country]/ and list the files with sizes.
Verify each file is non-empty. Never commit data/.
```

---

## 4. Build and sign the app

```text
You are in the PakMap repository (Android, Kotlin, Gradle). Goal: a signed release APK I can
install on my head unit.

Read README.md section "Building the app" first.
1. Check JDK 17 and the Android SDK (create local.properties with sdk.dir if missing).
2. Run ./gradlew testDebugUnitTest lintDebug and report the results; stop and tell me if
   anything fails.
3. If keystore.properties does not exist: create a release key with keytool in
   [FOLDER OUTSIDE THE REPOSITORY, e.g. C:/keys], generate a strong random password, and write
   keystore.properties in the project root pointing to it. Never put the key or the password
   inside the repository or in a commit; remind me to back up the key folder.
4. Run ./gradlew assembleRelease and give me the path and size of the APK.
Do not change the app's code or package name.
```

---

## 5. Prepare a USB stick for the head unit

```text
Goal: put PakMap on a USB stick for an old Android head unit.

Files to copy: the APK at [PATH TO APK] and the folder [PATH TO .../PakMap]
(if I have no map data, copy only the APK: PakMap then downloads the map over Wi-Fi —
see README "Online mode").
1. List the disks/volumes and identify the USB stick by its size and name. SHOW ME which disk
   you think it is and WAIT for my confirmation before changing anything.
2. If it is not FAT32 with an MBR partition table (old head units cannot read GPT/exFAT or
   "bootable" sticks), tell me that formatting ERASES EVERYTHING on it and ask for my explicit
   "yes". Only then: wipe it, create one MBR partition, format FAT32, label PAKMAP.
   (Windows needs an administrator prompt for this.)
3. Copy the APK and the PakMap folder to the top level of the stick and verify every file size
   matches the source.
4. Safely eject it.
Never touch any other disk. If anything is unclear about which disk is the stick, stop and ask.
```

---

## 6. Adapt PakMap to my country

```text
You are in the PakMap repository. Goal: adapt PakMap's defaults to [COUNTRY].

Read README.md and docs/MAPS.md "Other countries" first. Then:
1. Default speed limits per road type: core/settings/.../DriveSettings.kt (SpeedLimitSettings)
   and feature/map/.../road/SpeedLimits.kt (defaults + parsing of OSM maxspeed codes such as
   "PK:urban"). Set [COUNTRY]'s legal limits for cars and add its zone codes (e.g. "BD:urban").
   Update the unit tests that cover these values.
2. First-start map position before GPS: app/.../Prefs.kt DEFAULT_LAT / DEFAULT_LON → the
   capital of [COUNTRY].
3. Driving side: [LEFT / RIGHT]-hand traffic. The cockpit image is right-hand drive (steering
   wheel on the right). If [COUNTRY] drives on the right, re-render it with
   tools/car/render_cockpit.py using a negative x in EYE (needs Blender and the car model, see
   README "The car images"); otherwise leave it.
4. Run ./gradlew testDebugUnitTest lintDebug assembleDebug and fix anything that fails.
Keep changes small and explain each one. Do not rename the package unless I ask.
```

---

## 7. Update the data to the latest maps

```text
You are in the PakMap repository. Goal: refresh my [COUNTRY] data with the newest
OpenStreetMap, routing and Overture data.

Read docs/MAPS.md first. My current files are in [PATH TO PakMap folder].
1. Download the newest Mapsforge map and BRouter tiles (same names as before).
2. Fetch Overture places with the newest release (tools/places/fetch_overture_places.py) and
   rebuild the search index from the new map with --places; report places before/after.
3. Rebuild the 3D buildings with the newest Overture release (test area first, then all).
4. Compare old vs new sizes and counts and report them; put the new set in a new folder
   (do not overwrite the old one until I confirm).
Never commit data/.
```

---

## 8. Diagnose a problem on my head unit

```text
You are in the PakMap repository. My head unit has this problem: [DESCRIBE IT, e.g.
"Offline map not found", "no 3D buildings", "speed is wrong", "camera check finds nothing"].

Attached / pasted: [the head-unit-report.txt from Settings → Head unit → Head-unit report,
and/or photos of the screen].

1. Read README.md (Installing in the car, Online mode, Head-unit tools, Known limitations),
   docs/CONFIGURATION.md (settings, map source, data folders, files written) and the code that
   is involved (for storage: core/storage/.../PakMapFiles.kt; GPS: core/location; map:
   feature/map).
2. Explain the most likely cause in plain language, pointing to the evidence in the report.
3. If it needs a code fix: make the smallest fix, add or update a unit test that reproduces the
   problem, run ./gradlew testDebugUnitTest lintDebug assembleRelease, and tell me which APK to
   install. If it needs a different setup (folder names, USB format), give me the exact steps.
```
