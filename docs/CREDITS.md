# Credits & third-party licenses

PakMap is created by **Salman Khan** — [linkedin.com/in/salman0x01](https://www.linkedin.com/in/salman0x01/) — and released under the GNU GPL v3 (see `LICENSE`).

## 3D car model
This work is based on "2019 Honda Civic Type R (FK8)"
(https://sketchfab.com/3d-models/2019-honda-civic-type-r-fk8-8178eb7026084e6aad87bcb34aadb110)
by DisneyCars (https://sketchfab.com/supercarmodels),
licensed under CC-BY-4.0 (http://creativecommons.org/licenses/by/4.0/).

Changes: rendered to 2D sprites (rear and top views) with Blender — see `tools/car/`.
Shown in the app under *About* (long-press the GPS status chip).

## Map data
© OpenStreetMap contributors — ODbL 1.0 (https://www.openstreetmap.org/copyright).
Map files from the mapsforge project (https://download.mapsforge.org).

## Online map (optional)
Tiles from **OpenFreeMap** (https://openfreemap.org, free, no key) — © OpenMapTiles
(https://openmaptiles.org) © OpenStreetMap contributors (ODbL). The online theme
(`tools/theme/online-theme.template.xml`) is based on the VTM "openmaptiles" theme (LGPL-3.0),
recoloured with PakMap's palettes.

## Built-in voice
`app/src/main/assets/voice/*.wav` were generated with Piper TTS (GPL-3.0, run on a PC only) and the voice
"en_US-ljspeech-high" (rhasspy/piper-voices, MIT), trained on the LJ Speech dataset (public
domain, https://keithito.com/LJ-Speech-Dataset/). See `tools/voice/make_voice_clips.py`.

## Libraries
- Mapsforge VTM — LGPL-3.0 (https://github.com/mapsforge/vtm), incl. vtm-mvt / vtm-http
- OkHttp — Apache-2.0 (online map downloads)
- Mapbox Vector Tile (ci-cmg), Protocol Buffers, JTS — Apache-2.0 / BSD / EPL-2.0 (vector tile decoding)
- AndroidSVG — Apache-2.0

## 3D buildings

`pakistan-buildings.map` / `*-buildings.map` overlays are built by `tools/buildings` from the
[Overture Maps Foundation](https://overturemaps.org) buildings theme (ODbL 1.0), which merges
OpenStreetMap, Google Open Buildings (CC BY 4.0 / ODbL), Microsoft Global ML Building
Footprints (ODbL) and Esri Community Maps. Attribution: "© OpenStreetMap contributors,
Overture Maps Foundation, Google, Microsoft, Esri Community Maps". Shown in the app's About box.

## Places (search index)

Shops, restaurants and other places in `*-search.db` that OpenStreetMap lacks are merged in by
`tools/places/fetch_overture_places.py` + `tools/search-index` from the
[Overture Maps Foundation](https://overturemaps.org) places theme. Overture licenses each
places source separately (https://docs.overturemaps.org/attribution/):

- Meta, Microsoft, PinMeTo, Krick, RenderSEO, DAC, BrightQuery, Birdeye, Uberall,
  OpenTravel Alliance — CDLA-Permissive-2.0 (https://cdla.dev/permissive-2-0/)
- Foursquare — Apache-2.0: "Data from Foursquare. Copyright 2024 Foursquare Labs, Inc.
  All rights reserved." Transformed to the Overture schema, then to PakMap's search index.
  NOTICE: https://opensource.foursquare.com/places-notice-txt/
- AllThePlaces — CC0-1.0

Attribution: "Overture Maps Foundation, overturemaps.org". Shown in the app's About box.

