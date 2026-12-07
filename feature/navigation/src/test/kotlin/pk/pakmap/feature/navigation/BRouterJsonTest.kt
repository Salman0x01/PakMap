package pk.pakmap.feature.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class BRouterJsonTest {

    private val json = """
        {"type":"FeatureCollection","features":[{"type":"Feature",
          "properties":{"track-length":"420","total-time":"40",
            "voicehints":[[1,5,0,200,90],[2,13,2,120,0],[3,16,0,0,0]],
            "times":[0,10,25,40]},
          "geometry":{"type":"LineString","coordinates":[
            [74.3000,31.5000,210],[74.3000,31.5010,210],[74.3020,31.5010,211],[74.3020,31.5030,211]]}}]}
    """.trimIndent()

    @Test
    fun `parses geometry, times and maneuvers`() {
        val r = BRouterJson.parse(json)
        assertEquals(4, r.size)
        assertEquals(31.5010, r.lats[1], 1e-9)
        assertEquals(74.3000, r.lons[1], 1e-9)
        assertEquals(40.0, r.totalTimeS, 1e-9)
        // turn right, roundabout exit 2, (beeline dropped), arrive
        assertEquals(listOf(ManeuverType.TURN_RIGHT, ManeuverType.ROUNDABOUT, ManeuverType.ARRIVE), r.maneuvers.map { it.type })
        assertEquals(2, r.maneuvers[1].exit)
        assertEquals(3, r.maneuvers.last().index)
    }

    @Test
    fun `cumulative distance is measured from geometry`() {
        val r = BRouterJson.parse(json)
        assertEquals(0.0, r.cumDistM[0], 0.0)
        assertEquals(111.0, r.cumDistM[1], 2.0) // 0.001° latitude ≈ 111 m
        assertEquals(r.cumDistM[3], r.totalDistanceM, 0.0)
    }
}
