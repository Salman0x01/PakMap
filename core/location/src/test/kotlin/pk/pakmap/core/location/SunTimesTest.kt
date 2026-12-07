package pk.pakmap.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SunTimesTest {

    private val pkt = TimeZone.getTimeZone("Asia/Karachi") // UTC+5

    private fun pkTime(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        Calendar.getInstance(pkt).apply { clear(); set(y, mo - 1, d, h, mi) }.timeInMillis

    private fun minutesOfDayPk(ms: Long): Int =
        Calendar.getInstance(pkt).apply { timeInMillis = ms }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

    @Test
    fun `Peshawar in December rises about 7_00 and sets about 17_05`() {
        val (rise, set) = SunTimes.sunriseSunset(34.01, 71.52, pkTime(2026, 12, 7, 12, 0))!!
        assertEquals((7 * 60 + 0).toDouble(), minutesOfDayPk(rise).toDouble(), 10.0)
        assertEquals((17 * 60 + 5).toDouble(), minutesOfDayPk(set).toDouble(), 10.0)
    }

    @Test
    fun `Karachi in June rises about 5_43 and sets about 19_22`() {
        val (rise, set) = SunTimes.sunriseSunset(24.86, 67.01, pkTime(2026, 6, 21, 12, 0))!!
        assertEquals((5 * 60 + 43).toDouble(), minutesOfDayPk(rise).toDouble(), 10.0)
        assertEquals((19 * 60 + 22).toDouble(), minutesOfDayPk(set).toDouble(), 10.0)
    }

    @Test
    fun `day and night`() {
        assertFalse(SunTimes.isNight(31.55, 74.34, pkTime(2026, 12, 7, 13, 0)))
        assertTrue(SunTimes.isNight(31.55, 74.34, pkTime(2026, 12, 7, 21, 0)))
        assertTrue(SunTimes.isNight(31.55, 74.34, pkTime(2026, 12, 7, 5, 0)))
    }
}
