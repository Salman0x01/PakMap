package pk.pakmap.feature.navigation

/**
 * Decides *when* to speak, so prompts come at sensible distances and never repeat:
 * - an early prompt ("In 800 meters, turn left onto Mall Road"), further out at higher speed,
 * - a final prompt a few seconds before the maneuver ("Turn left now, then keep right").
 * Pure logic, unit-tested.
 */
class VoicePrompter {

    private enum class Stage { NONE, EARLY, FINAL }

    private var maneuverKey: Pair<Int, ManeuverType>? = null
    private var spoken = Stage.NONE

    /** Returns text to speak now, or null. */
    fun onProgress(p: RouteTracker.Progress, speedKmh: Float): String? {
        val m = p.nextManeuver ?: return null
        val key = m.index to m.type
        if (key != maneuverKey) {
            maneuverKey = key
            spoken = Stage.NONE
        }
        val d = p.distanceToManeuverM
        val mps = maxOf(speedKmh / 3.6f, 5f)
        val finalAt = maxOf(FINAL_MIN_M, (mps * FINAL_SECONDS).toDouble())
        val earlyAt = when {
            speedKmh > 90 -> 1500.0
            speedKmh > 50 -> 800.0
            else -> 300.0
        }

        if (spoken != Stage.FINAL && d <= finalAt) {
            spoken = Stage.FINAL
            if (m.type == ManeuverType.ARRIVE) return "You have arrived at your destination"
            val then = p.thenManeuver?.let { ", then ${Instructions.action(it).replaceFirstChar(Char::lowercase)}" } ?: ""
            return Instructions.full(m) + " now" + then
        }
        if (spoken == Stage.NONE && d <= earlyAt && d > finalAt * 1.5) {
            spoken = Stage.EARLY
            if (m.type == ManeuverType.ARRIVE) return "In ${Instructions.spokenDistance(d)}, you will arrive"
            return "In ${Instructions.spokenDistance(d)}, " + Instructions.full(m).replaceFirstChar(Char::lowercase)
        }
        return null
    }

    /** Call when a new route is loaded so stale stages don't carry over. */
    fun reset() {
        maneuverKey = null
        spoken = Stage.NONE
    }

    private companion object {
        const val FINAL_SECONDS = 6f
        const val FINAL_MIN_M = 40.0
    }
}
