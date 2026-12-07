package pk.pakmap.feature.search

/**
 * Place types the driver can highlight on the map and list by distance.
 * [id] must match the place table in tools/theme/build-themes.ps1 (unit-tested);
 * [dbCategories] are the OSM values stored in the search index's `category` column.
 */
enum class PoiFilter(val id: String, val label: String, val dbCategories: Set<String>) {
    FUEL("fuel", "Fuel", setOf("fuel")),
    FOOD("food", "Food", setOf("restaurant", "fast_food", "cafe", "food_court")),
    HOTEL("hotel", "Hotels", setOf("hotel", "motel", "guest_house", "hostel")),
    HOSPITAL("hospital", "Hospitals", setOf("hospital", "clinic", "doctors")),
    PHARMACY("pharmacy", "Pharmacy", setOf("pharmacy")),
    ATM("atm", "ATM / Bank", setOf("atm", "bank")),
    POLICE("police", "Police", setOf("police")),
    // Mapsforge maps keep most mosques as building=mosque (index category "mosque").
    MOSQUE("mosque", "Mosques", setOf("mosque", "place_of_worship")),
    PARKING("parking", "Parking", setOf("parking")),
    CAR("car", "Car service", setOf("car_repair", "tyres", "car", "car_parts")),
    MARKET("market", "Markets", setOf("supermarket", "convenience", "mall", "department_store"));

    companion object {
        val ids: Set<String> = entries.map { it.id }.toSet()
        fun byId(id: String): PoiFilter? = entries.firstOrNull { it.id == id }
    }
}
