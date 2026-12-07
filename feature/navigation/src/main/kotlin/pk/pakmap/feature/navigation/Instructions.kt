package pk.pakmap.feature.navigation

import kotlin.math.roundToInt

/** English text for maneuvers and distances (screen + voice). */
object Instructions {

    fun action(m: Maneuver): String = when (m.type) {
        ManeuverType.STRAIGHT -> "Continue straight"
        ManeuverType.TURN_LEFT -> "Turn left"
        ManeuverType.TURN_SLIGHT_LEFT -> "Bear left"
        ManeuverType.TURN_SHARP_LEFT -> "Turn sharp left"
        ManeuverType.TURN_RIGHT -> "Turn right"
        ManeuverType.TURN_SLIGHT_RIGHT -> "Bear right"
        ManeuverType.TURN_SHARP_RIGHT -> "Turn sharp right"
        ManeuverType.KEEP_LEFT -> "Keep left"
        ManeuverType.KEEP_RIGHT -> "Keep right"
        ManeuverType.EXIT_LEFT -> "Take the exit on the left"
        ManeuverType.EXIT_RIGHT -> "Take the exit on the right"
        // Never "U-turn now": on divided roads the driver waits for a legal, safe opening.
        ManeuverType.U_TURN -> "Make a U-turn when it is safe and allowed"
        ManeuverType.ROUNDABOUT ->
            if (m.exit > 0) "At the roundabout, take the ${ordinal(m.exit)} exit" else "Enter the roundabout"
        ManeuverType.ARRIVE -> "Arrive at your destination"
    }

    /** "Turn left onto Mall Road" */
    fun full(m: Maneuver): String {
        val road = m.roadName
        return if (road != null && m.type != ManeuverType.ARRIVE) "${action(m)} onto $road" else action(m)
    }

    /** Short distance for the screen: "80 m", "350 m", "1.2 km", "15 km". */
    fun distance(m: Double): String = when {
        m < 50 -> "${(m / 5).roundToInt() * 5} m"
        m < 1000 -> "${(m / 50).roundToInt() * 50} m"
        m < 10_000 -> String.format(java.util.Locale.US, "%.1f km", m / 1000)
        else -> "${(m / 1000).roundToInt()} km"
    }

    /** Spoken distance: "200 meters", "1.5 kilometers". */
    fun spokenDistance(m: Double): String = when {
        m < 1000 -> "${maxOf(50, (m / 50).roundToInt() * 50)} meters"
        m < 10_000 -> {
            val km = (m / 100).roundToInt() / 10.0
            if (km % 1.0 == 0.0) "${km.toInt()} kilometers" else "$km kilometers"
        }
        else -> "${(m / 1000).roundToInt()} kilometers"
    }

    /** "1 h 05 min", "12 min", "< 1 min" */
    fun duration(seconds: Double): String {
        val min = (seconds / 60).roundToInt()
        return when {
            min < 1 -> "< 1 min"
            min < 60 -> "$min min"
            else -> String.format(java.util.Locale.US, "%d h %02d min", min / 60, min % 60)
        }
    }

    private fun ordinal(n: Int) = when (n) {
        1 -> "first"; 2 -> "second"; 3 -> "third"; 4 -> "fourth"; 5 -> "fifth"; 6 -> "sixth"
        else -> "${n}th"
    }
}
