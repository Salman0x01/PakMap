"""
Downloads building footprints from the latest Overture Maps release (OpenStreetMap + Google
Open Buildings + Microsoft ML Buildings + Esri, de-duplicated by Overture) for an area, and
writes them as GeoJSON-lines .csv.gz in the same format as Microsoft's footprint files, so
BuildBuildingsMap can read either.

Buildings whose only source is OpenStreetMap are skipped: those are already in pakistan.map.
Height is Overture's `height`, else `num_floors` x 3.2 m, else -1 (the app's default).

Usage (needs `pip install duckdb`; reads Overture's public S3 bucket, no account):
  python -I fetch_overture.py --release 2026-11-18.0 --bbox 71.44,34.01,71.56,34.13 --out warsak.csv.gz
  python -I fetch_overture.py --release 2026-11-18.0 --bbox 60.8,23.6,77.9,37.1 --out pakistan.csv.gz \
         --tiles-from data/raw/msbuildings

  --tiles-from  keep only buildings inside the zoom-9 quadkey tiles named by the files in that
                folder (Microsoft's Pakistan tile list): the bbox alone also covers large parts of
                India, Afghanistan and Iran.

Licence: Overture buildings are ODbL; credit "© OpenStreetMap contributors, Overture Maps
Foundation, Google, Microsoft, Esri Community Maps" (see docs/CREDITS.md).
"""
import argparse
import gzip
import json
import sys
import time

import duckdb

FLOOR_HEIGHT_M = 3.2


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--release", required=True, help="Overture release, e.g. 2026-11-18.0")
    p.add_argument("--bbox", required=True, help="minLon,minLat,maxLon,maxLat")
    p.add_argument("--out", required=True)
    p.add_argument("--tiles-from", help="folder of <quadkey>.csv.gz files limiting the area")
    a = p.parse_args()
    x0, y0, x1, y1 = (float(v) for v in a.bbox.split(","))

    con = duckdb.connect()
    for ext in ("httpfs", "spatial"):
        con.execute(f"INSTALL {ext}; LOAD {ext};")
    con.execute("SET s3_region='us-west-2'")
    src = f"s3://overturemaps-us-west-2/release/{a.release}/theme=buildings/type=building/*"

    tile_filter = ""
    if a.tiles_from:
        tiles = quadkey_tiles(a.tiles_from)
        con.execute("CREATE TABLE keep_tiles (z INTEGER, tx INTEGER, ty INTEGER)")
        con.executemany("INSERT INTO keep_tiles VALUES (?, ?, ?)", tiles)
        zoom = tiles[0][0]
        if any(t[0] != zoom for t in tiles):
            sys.exit("--tiles-from: all quadkeys must have the same zoom")
        n = 1 << zoom
        cx = "((bbox.xmin + bbox.xmax) / 2)"
        cy = "radians((bbox.ymin + bbox.ymax) / 2)"
        tile_filter = f"""
              AND (CAST(floor(({cx} + 180) / 360 * {n}) AS INTEGER),
                   CAST(floor((1 - ln(tan({cy}) + 1 / cos({cy})) / pi()) / 2 * {n}) AS INTEGER))
                  IN (SELECT (tx, ty) FROM keep_tiles)"""
        print(f"Limiting to {len(tiles)} zoom-{zoom} tiles", file=sys.stderr)

    # One row per outer polygon (multipolygons are split).
    sql = f"""
        SELECT ST_AsGeoJSON(d.geom) AS geom,
               coalesce(height, num_floors * {FLOOR_HEIGHT_M}, -1) AS h
        FROM (
            SELECT height, num_floors, UNNEST(ST_Dump(geometry)) AS d
            FROM read_parquet('{src}', hive_partitioning = 1)
            WHERE bbox.xmin >= {x0} AND bbox.xmax <= {x1} AND bbox.ymin >= {y0} AND bbox.ymax <= {y1}
              AND NOT list_bool_and(list_transform(sources, lambda s: s.dataset = 'OpenStreetMap'))
              {tile_filter}
        )
        WHERE ST_GeometryType(d.geom) = 'POLYGON'
    """
    t = time.time()
    cur = con.execute(sql)
    n = 0
    with gzip.open(a.out, "wt", encoding="utf-8", compresslevel=6) as f:
        while True:
            rows = cur.fetchmany(50_000)
            if not rows:
                break
            for geom, h in rows:
                f.write('{"type": "Feature", "properties": {"height": %s}, "geometry": %s}\n'
                        % (json.dumps(round(float(h), 1)), geom))
            n += len(rows)
            print(f"  {n:,} buildings", file=sys.stderr)
    print(f"Wrote {n:,} buildings to {a.out} in {time.time() - t:.0f}s")


def quadkey_tiles(folder):
    """(zoom, x, y) of every <quadkey>.csv.gz in folder."""
    import os
    out = []
    for name in sorted(os.listdir(folder)):
        qk = name.split(".")[0]
        if not qk.isdigit():
            continue
        x = y = 0
        for ch in qk:
            d = int(ch)
            x = (x << 1) | (d & 1)
            y = (y << 1) | (d >> 1)
        out.append((len(qk), x, y))
    if not out:
        sys.exit(f"No quadkey files in {folder}")
    return out


if __name__ == "__main__":
    main()
