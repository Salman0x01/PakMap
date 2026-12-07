"""
Downloads named places (shops, restaurants, fuel, clinics, ...) from the latest Overture Maps
release for an area and writes them as a compact CSV(.gz) that the search-index tool merges
into PakMap's offline search database (OpenStreetMap maps very few shops in Pakistan).

Each Overture category is mapped to the OSM-style value PakMap's place filters use
(feature/search/.../PoiFilter.kt): fuel, restaurant, fast_food, cafe, hotel, hospital, clinic,
pharmacy, atm, bank, police, mosque, parking, car_repair, supermarket, convenience, mall, ...;
other retail stores become "shop". Places without a PakMap equivalent keep Overture's own
basic category (still searchable by name, never shown by a filter chip).

Skipped: closed places (operating_status), nameless ones, confidence below --min-confidence,
and (with --country) places whose address is in another country: a bounding box alone also
covers neighbours, and every Overture place carries an address country.

Usage (needs `pip install duckdb`; reads Overture's public S3 bucket, no account):
  python -I fetch_overture_places.py --release 2026-11-18.0 --bbox 60.8,23.6,77.9,37.1 \
         --country PK --out data/raw/overture-places/pakistan-places.csv.gz

Output columns: name, category, detail, kind, area, address, lat, lon, confidence
  category  PakMap/OSM-style value (see CATEGORY_BY_TERM)
  detail    Overture's most specific category, words separated by spaces (extra search words)
  kind      always "poi"
  area      address locality (used only where the search index knows no nearby town)

Licence: Overture places are CDLA-Permissive-2.0 (Meta, Microsoft and others), Apache-2.0
(Foursquare) and CC0-1.0 (AllThePlaces); see docs/CREDITS.md.
"""
import argparse
import csv
import gzip
import sys
import time

KIND = "poi"
DEFAULT_MIN_CONFIDENCE = 0.5
CLOSED_STATUSES = ("permanently_closed", "temporarily_closed")
COLUMNS = ("name", "category", "detail", "kind", "area", "address", "lat", "lon", "confidence")
COORD_DECIMALS = 6
CONFIDENCE_DECIMALS = 3
FETCH_BATCH = 50_000

# Overture taxonomy term -> PakMap category. A place's hierarchy (root ... most specific) is
# checked from its most specific term upwards; the first term listed here wins, so e.g.
# shopping > specialty_store > pharmacy_and_drug_store > pharmacy becomes "pharmacy", not "shop".
CATEGORY_BY_TERM = {
    # Fuel
    "gas_station": "fuel",
    "fueling_station": "fuel",
    "ev_charging_station": "charging_station",
    # Food
    "fast_food_restaurant": "fast_food",
    "casual_eatery": "fast_food",
    "sandwich_shop": "fast_food",
    "food_court": "food_court",
    "bakery": "bakery",
    "dessert_shop": "ice_cream",
    "ice_cream_shop": "ice_cream",
    "candy_store": "confectionery",
    "cafe": "cafe",
    "coffee_shop": "cafe",
    "tea_room": "cafe",
    "non_alcoholic_beverage_venue": "cafe",
    "restaurant": "restaurant",
    "food_and_drink": "restaurant",
    # Lodging
    "motel": "motel",
    "hostel": "hostel",
    "guest_house": "guest_house",
    "private_lodging": "guest_house",
    "lodge": "guest_house",
    "hotel": "hotel",
    "resort": "hotel",
    "lodging": "hotel",
    # Health
    "hospital": "hospital",
    "doctors_office": "doctors",
    "dental_clinic": "clinic",
    "outpatient_care_facility": "clinic",
    "pharmacy": "pharmacy",
    "pharmacy_and_drug_store": "pharmacy",
    # Money
    "atm": "atm",
    "bank": "bank",
    "bank_or_credit_union": "bank",
    # Police
    "police_station": "police",
    # Worship
    "muslim_place_of_worship": "mosque",
    "christian_place_of_worship": "church",
    "hindu_place_of_worship": "temple",
    "sikh_place_of_worship": "temple",
    "buddhist_place_of_worship": "temple",
    "place_of_worship": "place_of_worship",
    # Parking
    "parking": "parking",
    # Car service
    "tire_dealer_and_repair": "tyres",
    "tire_shop": "tyres",
    "car_wash": "car_wash",
    "auto_detailing": "car_wash",
    "automotive_repair": "car_repair",
    "oil_change_station": "car_repair",
    "auto_body_shop": "car_repair",
    "automotive_service": "car_repair",
    "auto_parts_store": "car_parts",
    "vehicle_parts_store": "car_parts",
    "auto_dealer": "car",
    "motorcycle_repair": "motorcycle_repair",
    # Markets
    "supermarket": "supermarket",
    "superstore": "supermarket",
    "discount_store": "supermarket",
    "warehouse_club_store": "supermarket",
    "grocery_store": "convenience",
    "convenience_store": "convenience",
    "food_and_beverage_store": "convenience",
    "shopping_mall": "mall",
    "department_store": "department_store",
    "market": "marketplace",
    # Everything else people buy things in
    "shopping": "shop",
    # A few common non-retail types, OSM-style
    "school": "school",
    "college_university": "university",
    "post_office": "post_office",
    "bus_station": "bus_station",
}


def classify(hierarchy, basic_category=None, primary=None):
    """(category, detail) for an Overture place, or (None, None) if it has no category at all.

    hierarchy: taxonomy.hierarchy, root first (may be None); basic_category / primary are
    fallbacks for places outside CATEGORY_BY_TERM.
    """
    terms = [t for t in (hierarchy or []) if t]
    detail_term = terms[-1] if terms else (primary or basic_category)
    detail = detail_term.replace("_", " ") if detail_term else None
    for term in reversed(terms):
        category = CATEGORY_BY_TERM.get(term)
        if category:
            return category, detail
    fallback = basic_category or primary or detail_term
    return (fallback, detail) if fallback else (None, None)


def clean(text):
    """One-line, trimmed text, or "" for None."""
    return " ".join(str(text).split()) if text is not None else ""


def to_row(name, hierarchy, basic_category, primary, locality, freeform, lat, lon, confidence):
    """CSV row for one place, or None if it has no usable name or category."""
    name = clean(name)
    category, detail = classify(hierarchy, basic_category, primary)
    if not name or not category:
        return None
    return (name, category, detail or "", KIND, clean(locality), clean(freeform),
            round(lat, COORD_DECIMALS), round(lon, COORD_DECIMALS),
            round(confidence, CONFIDENCE_DECIMALS))


def main():
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    p.add_argument("--release", required=True, help="Overture release, e.g. 2026-11-18.0")
    p.add_argument("--bbox", required=True, help="minLon,minLat,maxLon,maxLat")
    p.add_argument("--out", required=True, help="output .csv or .csv.gz")
    p.add_argument("--country", help="ISO 3166-1 alpha-2 code: keep only places addressed there, e.g. PK")
    p.add_argument("--min-confidence", type=float, default=DEFAULT_MIN_CONFIDENCE,
                   help=f"drop places Overture is less sure exist (0..1, default {DEFAULT_MIN_CONFIDENCE})")
    a = p.parse_args()
    x0, y0, x1, y1 = (float(v) for v in a.bbox.split(","))

    import duckdb  # imported here so the mapping above can be unit-tested without it

    con = duckdb.connect()
    con.execute("INSTALL httpfs; LOAD httpfs;")
    con.execute("SET s3_region='us-west-2'")
    src = f"s3://overturemaps-us-west-2/release/{a.release}/theme=places/type=place/*"

    params = [x0, x1, y0, y1, a.min_confidence, list(CLOSED_STATUSES)]
    country_filter = ""
    if a.country:
        country_filter = "AND addresses[1].country = ?"
        params.append(a.country.upper())
    sql = f"""
        SELECT names.primary, taxonomy.hierarchy, basic_category, taxonomy.primary,
               addresses[1].locality, addresses[1].freeform,
               (bbox.ymin + bbox.ymax) / 2, (bbox.xmin + bbox.xmax) / 2, confidence
        FROM read_parquet('{src}', hive_partitioning = 1)
        WHERE bbox.xmin BETWEEN ? AND ? AND bbox.ymin BETWEEN ? AND ?
          AND confidence >= ?
          AND NOT list_contains(?, coalesce(operating_status, 'open'))
          AND nullif(trim(names.primary), '') IS NOT NULL
          {country_filter}
    """
    t = time.time()
    cur = con.execute(sql, params)
    written = skipped = 0
    opener = gzip.open if a.out.endswith(".gz") else open
    with opener(a.out, "wt", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(COLUMNS)
        while True:
            rows = cur.fetchmany(FETCH_BATCH)
            if not rows:
                break
            for r in rows:
                row = to_row(*r)
                if row is None:
                    skipped += 1
                else:
                    w.writerow(row)
                    written += 1
            print(f"  {written:,} places", file=sys.stderr)
    print(f"Wrote {written:,} places to {a.out} ({skipped:,} without a category) in {time.time() - t:.0f}s")


if __name__ == "__main__":
    main()
