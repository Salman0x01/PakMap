package pk.pakmap.core.location

/** A plain geographic coordinate (WGS84 degrees). */
data class LatLon(val lat: Double, val lon: Double) {
    fun distanceTo(other: LatLon): Double = Geo.distanceM(lat, lon, other.lat, other.lon)
}
