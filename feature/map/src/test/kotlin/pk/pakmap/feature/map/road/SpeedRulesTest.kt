package pk.pakmap.feature.map.road

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedRulesTest {

    @Test
    fun `parses common maxspeed formats`() {
        assertEquals(80, SpeedLimits.parseMaxspeed("80"))
        assertEquals(60, SpeedLimits.parseMaxspeed("60 km/h"))
        assertEquals(80, SpeedLimits.parseMaxspeed("50 mph"))
        assertEquals(50, SpeedLimits.parseMaxspeed("PK:urban"))
        assertNull(SpeedLimits.parseMaxspeed("none"))
        assertNull(SpeedLimits.parseMaxspeed(null))
    }

    @Test
    fun `tagged limit wins over default`() {
        val road = RoadInfo("Canal Road", null, RoadClass.PRIMARY, 60)
        assertEquals(60, road.limitKmh)
        assertEquals(120, RoadInfo(null, "M-2", RoadClass.MOTORWAY, null).limitKmh)
    }

    @Test
    fun `display name combines ref and name`() {
        assertEquals("M-2 · Lahore-Islamabad Motorway", RoadInfo("Lahore-Islamabad Motorway", "M-2", RoadClass.MOTORWAY, null).displayName)
        assertEquals("Residential street", RoadInfo(null, null, RoadClass.RESIDENTIAL, null).displayName)
    }

    @Test
    fun `overspeed starts beyond tolerance and clears with hysteresis`() {
        val m = OverspeedMonitor(toleranceKmh = 5)
        assertFalse(m.update(74f, 70, 0).started)
        val start = m.update(76f, 70, 1_000)
        assertTrue(start.started && start.beep && start.voice)
        assertTrue(m.isOverspeed)
        m.update(74f, 70, 2_000) // inside hysteresis band: still over
        assertTrue(m.isOverspeed)
        assertTrue(m.update(72f, 70, 3_000).ended)
    }

    @Test
    fun `beeps faster the more you are over the limit`() {
        val m = OverspeedMonitor(toleranceKmh = 0)
        assertEquals(10_000L, m.beepIntervalMs(8f))
        assertEquals(5_000L, m.beepIntervalMs(15f))
        assertEquals(2_000L, m.beepIntervalMs(25f))
    }

    @Test
    fun `25 over beeps every 2 s and speaks every 5 s`() {
        val m = OverspeedMonitor(toleranceKmh = 0)
        m.update(95f, 70, 0) // start: beep + voice
        val beeps = mutableListOf<Long>()
        val voices = mutableListOf<Long>()
        for (t in 1_000L..10_000L step 1_000L) {
            val a = m.update(95f, 70, t)
            if (a.beep) beeps += t
            if (a.voice) voices += t
        }
        assertEquals(listOf(5_000L, 10_000L), voices)
        assertEquals(listOf(2_000L, 4_000L, 7_000L, 9_000L), beeps) // voice moments replace a beep
    }

    @Test
    fun `just over the limit beeps every 10 s when voice is off`() {
        val m = OverspeedMonitor(toleranceKmh = 0, voiceMs = Long.MAX_VALUE)
        m.update(75f, 70, 0)
        val beeps = (1_000L..20_000L step 1_000L).filter { m.update(75f, 70, it).beep }
        assertEquals(listOf(10_000L, 20_000L), beeps)
    }

    @Test
    fun `unknown limit ends any warning`() {
        val m = OverspeedMonitor()
        m.update(100f, 70, 0)
        assertTrue(m.update(100f, null, 1_000).ended)
    }
}
