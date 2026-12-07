# Map data guide

> 🤖 **Using an AI coding agent (Claude Code or similar)?** Paste a prompt from
> [AI_PROMPTS.md](AI_PROMPTS.md) instead of following this guide by hand: it reads this guide
> and does the steps for you — [whole country](AI_PROMPTS.md#1-build-a-complete-offline-data-set-for-a-country),
> [only 3D buildings](AI_PROMPTS.md#2-build-only-the-3d-buildings-map-test-area-first),
> [map + search + routing](AI_PROMPTS.md#3-build-only-the-base-map-search-and-routing),
> [update to the latest data](AI_PROMPTS.md#7-update-the-data-to-the-latest-maps).

> 📦 **Pakistan data set ready-made:** email [salman@xhack.io](mailto:salman@xhack.io) and it
> will be sent to you — no building needed.

> 🌐 **No time to build data?** With internet (Wi-Fi / phone hotspot) PakMap downloads the map
> automatically when no offline map is installed (Settings → Map → Map source: *Auto*). See
> the README section *Online mode*. Offline data below adds search, routing, radar, speed
> limits and dense 3D buildings — and works with no connection at all.

PakMap reads four kinds of offline data from a folder named **`PakMap`** on internal storage,
an SD card or a USB stick (names are matched ignoring upper/lower case):

```
PakMap/
├── maps/<country>.map              base map: roads, areas, places, labels   (required)
├── maps/<country>-buildings.map    3D building footprints overlay            (optional)
├── search/<country>-search.db      offline search index                      (optional, needed for search)
└── routing/segments4/*.rd5         routing tiles                             (optional, needed for navigation)
```

Any `.map` file not ending in `-buildings.map` is the base map (newest wins); every
`*-buildings.map` is drawn on top of it from zoom 14. For all of Pakistan the full set is about
1.7 GB. Tools run on a PC (Windows, Linux or macOS) with JDK 17; commands below are run from
the project root (`gradlew.bat` on Windows).

---

## 1. Base map (`<country>.map`)

The easiest source is the **prebuilt Mapsforge maps** (OpenStreetMap data, refreshed regularly):

```
https://download.mapsforge.org/maps/v5/asia/pakistan.map          (~190 MB)
```

Browse `https://download.mapsforge.org/maps/v5/` for other continents and countries.

**Build it yourself** (for the very latest OSM data or a custom area): download the country's
`.osm.pbf` from Geofabrik (`https://download.geofabrik.de/`, updated daily) and convert it
with **Osmosis** + the **mapsforge-map-writer** plugin:

```
osmosis --read-pbf pakistan-latest.osm.pbf --mapfile-writer file=pakistan.map type=hd
```

`type=hd` keeps the work on disk (needed for big countries). The default tag mapping is fine.

## 2. 3D buildings (`<country>-buildings.map`)

> 🤖 AI agent: [prompt 2](AI_PROMPTS.md#2-build-only-the-3d-buildings-map-test-area-first).

OpenStreetMap has few buildings in Pakistan (355 vs 42,906 around Warsak Road), so PakMap adds
**Overture Maps** buildings (Google Open Buildings + Microsoft ML + Esri + OSM, merged and
de-duplicated by Overture, ODbL). Two steps:

**a) Download the footprints** with DuckDB (reads Overture's public S3 bucket, no account):

```
python -m venv .venv && .venv/Scripts/pip install duckdb        # once
python -I tools/buildings/fetch_overture.py --release 2026-11-18.0 \
       --bbox 60.8,23.6,77.9,37.1 --out data/raw/overture-pk/pakistan.csv.gz \
       --tiles-from data/raw/msbuildings
```

- `--release`: latest release name from https://docs.overturemaps.org/release-notes/
- `--bbox`: `minLon,minLat,maxLon,maxLat` of the country.
- `--tiles-from` (optional): a folder of `<quadkey>.csv.gz` file names (zoom-9 quadkeys, as in
  Microsoft's `dataset-links.csv` for your country) to keep only buildings inside the country —
  a bounding box alone also covers neighbours. Without it you get the whole box.
- Buildings already in OpenStreetMap are skipped (the base map has them). Pakistan: 61 million
  buildings, ~16 min.

**b) Build the overlay map**:

```
gradlew :tools:buildings:run --args="--base data/out/pakistan.map \
        --footprints data/raw/overture-pk --out data/out/pakistan-buildings.map \
        --work data/work/buildings --threads 12"
```

It drops footprints that overlap OSM buildings, sit on a carriageway (real road widths, so
roadside shops stay), lie inside fuel stations / car parks, or are tiny (< 15 m²). Pakistan:
52.8 million buildings kept, 1.3 GB, ~70 min, needs ~16 GB RAM (`-Xmx16g` in
`tools/buildings/build.gradle.kts`).

FAT32 sticks can't hold files over 4 GB: split very large countries by region (run the tool
per bounding box) — every `*-buildings.map` is loaded.

Try a small area first (e.g. `--bbox 71.40,33.98,71.60,34.16` for Warsak Road) to check the
result in the app before building a whole country.

## 3. Search index (`<country>-search.db`)

Built from the base map (names, types, nearest town for each place), optionally enriched with
**Overture Maps places** — OpenStreetMap maps few shops in Pakistan (around Warsak Road,
Peshawar: 1 fuel station and 8 restaurants within 3 km), Overture adds the shops, restaurants,
clinics, … that Google-style "nearby" lists show.

**a) Download the places** (same venv as the buildings step; ~1 min for Pakistan):

```
python -I tools/places/fetch_overture_places.py --release 2026-11-18.0 \
       --bbox 60.8,23.6,77.9,37.1 --country PK \
       --out data/raw/overture-places/pakistan-places.csv.gz
```

- `--country`: ISO code; keeps only places whose address is in that country (the bounding box
  also covers neighbours). Omit it to keep the whole box.
- `--min-confidence` (default 0.5): drop places Overture is less sure exist.
- Closed and nameless places are skipped. Overture's categories are mapped to the values the
  app's place filters use (`fuel`, `restaurant`, `hotel`, `clinic`, `pharmacy`, `bank`,
  `mosque`, `car_repair`, `supermarket`, …); other retail stores become `shop` (the *Shops*
  chip). Pakistan: ~168,000 places.

**b) Build the index** (leave out `--places` for an OpenStreetMap-only index):

```
gradlew :tools:search-index:run --args="data/out/pakistan.map data/out/search/pakistan-search.db \
        --places data/raw/overture-places/pakistan-places.csv.gz"
```

Overture places with a similar name within 100 m of a map POI are skipped as duplicates (a map
POI with only a generic category, e.g. a named building, takes over Overture's category).
They rank just below the map's own POIs in search results. Pakistan: 310,000 places,
~65 MB, a few minutes (OpenStreetMap only: 149,000 places, ~26 MB).

## 4. Routing (`routing/segments4/*.rd5`)

PakMap routes with **BRouter**, using its prebuilt routing tiles (OpenStreetMap, rebuilt
weekly). Each tile covers 5° × 5°, named by its south-west corner:

```
https://brouter.de/brouter/segments4/E70_N30.rd5
```

Download every tile overlapping your country. Pakistan needs 13:
`E60_N25 E60_N30 E60_N35 E65_N20 E65_N25 E65_N30 E65_N35 E70_N20 E70_N25 E70_N30 E70_N35
E75_N30 E75_N35` (~165 MB). Tile for a point: `E{floor(lon/5)*5}_N{floor(lat/5)*5}`
(`W`/`S` for negative values).

## 5. Copy to the head unit

Put the files in the `PakMap/…` layout above on the USB stick (FAT32, MBR) or internal
storage and start PakMap. Settings → Head unit → *Head-unit report* shows where it found
the storage if something is missing.

---

## Other countries (do it yourself)

PakMap is open source and works for any country.

> 🤖 **Fastest way:** paste [prompt 1](AI_PROMPTS.md#1-build-a-complete-offline-data-set-for-a-country)
> (all data for your country) and then [prompt 6](AI_PROMPTS.md#6-adapt-pakmap-to-my-country)
> (speed limits, start position, driving side) into your AI coding agent.

To make your own data set by hand:

1. **Base map**: download `<country>.map` from `download.mapsforge.org/maps/v5/<continent>/`
   (or build it from Geofabrik, step 1).
2. **Routing**: download the `segments4` tiles covering your country (step 4).
3. **Search**: run the search-index tool on your `.map` (step 3), with Overture places
   (`fetch_overture_places.py --bbox … --country <ISO code>`) for shops and other places.
4. **Buildings** (optional): run `fetch_overture.py` with your country's bounding box and the
   buildings tool (step 2). For the `--tiles-from` filter, use the zoom-9 quadkeys Microsoft
   lists for your country in
   `https://minedbuildings.z5.web.core.windows.net/global-buildings/dataset-links.csv`
   (create empty files named `<quadkey>.csv.gz` in a folder, or download them).
5. Copy everything into `PakMap/` and install the APK. File names don't matter as long as the
   folders and extensions are right.

**Worth adjusting for your country** (all in Settings, no rebuild needed):

- **Default speed limits** per road type (Pakistan defaults: motorway 120, national highway
  80, main roads 70, secondary 60, local 50, residential 40, service 30). Signed limits from
  OpenStreetMap (`maxspeed`) are used where mapped; country codes like `PK:urban` are parsed
  in `feature/map/.../road/SpeedLimits.kt` — add your country's codes there.
- **Driving side**: the cockpit image is right-hand drive (the steering wheel on the right);
  re-render it for left-hand drive with `tools/car/render_cockpit.py` (change `EYE`'s x to
  negative).

**In the code** (small, for a proper port):

- First-start position before any GPS fix: `app/src/main/kotlin/pk/pakmap/Prefs.kt`
  (`DEFAULT_LAT` / `DEFAULT_LON`).
- Place types offered in the Places panel: `feature/search/.../PoiFilter.kt` (keep the ids in
  sync with `tools/theme/build-themes.ps1`, then regenerate the themes).
- Map colours: `tools/theme/pakmap-theme.template.xml` + palettes in `build-themes.ps1`
  (`powershell tools/theme/build-themes.ps1`).
- App name / package (`pk.pakmap`): `app/build.gradle.kts`.

## Licences of the data

- OpenStreetMap data: ODbL — credit "© OpenStreetMap contributors".
- Overture buildings: ODbL (includes Google Open Buildings, Microsoft, Esri) — credit
  "© OpenStreetMap contributors, Overture Maps Foundation, Google, Microsoft, Esri Community Maps".
- Overture places (search index): CDLA-Permissive-2.0 (Meta, Microsoft, …), Apache-2.0
  (Foursquare) and CC0 (AllThePlaces) — credit "Overture Maps Foundation, overturemaps.org"
  and Foursquare's notice (see docs/CREDITS.md).
- BRouter tiles: derived from OSM (ODbL).

Keep these credits in the app's About box (`about_body` in `app/src/main/res/values/strings.xml`)
if you redistribute maps.
