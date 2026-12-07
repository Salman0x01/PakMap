package pk.pakmap.feature.search

/**
 * Place types the driver can highlight on the map and list by distance.
 * [id] must match the place table in tools/theme/build-themes.ps1 (unit-tested);
 * [dbCategories] are the OSM values stored in the search index's `category` column; places merged
 * from Overture use the same values (tools/places/fetch_overture_places.py), retail stores as "shop".
 */
enum class PoiFilter(val id: String, val label: String, val dbCategories: Set<String>) {
    FUEL("fuel", "Fuel", setOf("fuel")),
    FOOD("food", "Food", setOf("restaurant", "fast_food", "cafe", "food_court", "ice_cream", "bakery")),
    HOTEL("hotel", "Hotels", setOf("hotel", "motel", "guest_house", "hostel")),
    HOSPITAL("hospital", "Hospitals", setOf("hospital", "clinic", "doctors")),
    PHARMACY("pharmacy", "Pharmacy", setOf("pharmacy")),
    ATM("atm", "ATM / Bank", setOf("atm", "bank")),
    POLICE("police", "Police", setOf("police")),
    // Mapsforge maps keep most mosques as building=mosque (index category "mosque").
    MOSQUE("mosque", "Mosques", setOf("mosque", "place_of_worship")),
    PARKING("parking", "Parking", setOf("parking")),
    CAR("car", "Car service", setOf("car_repair", "tyres", "car", "car_parts", "car_wash")),
    MARKET("market", "Markets", setOf("supermarket", "convenience", "mall", "department_store", "marketplace")),
    SHOP("shop", "Shops", SHOP_CATEGORIES);

    companion object {
        val ids: Set<String> = entries.map { it.id }.toSet()
        fun byId(id: String): PoiFilter? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Retail stores: "shop" (Overture's general bucket) plus the OSM shop=* values the base map has.
 * Keep in sync with the `shop` row in tools/theme/build-themes.ps1.
 */
private val SHOP_CATEGORIES: Set<String> = setOf(
    "shop", "clothes", "shoes", "fabric", "jewelry", "electronics", "mobile_phone", "computer",
    "hardware", "doityourself", "furniture", "books", "stationery", "gift", "variety_store",
    "general", "kiosk", "butcher", "greengrocer", "confectionery", "optician", "cosmetics",
    "sports", "toys", "bicycle", "motorcycle",
)
