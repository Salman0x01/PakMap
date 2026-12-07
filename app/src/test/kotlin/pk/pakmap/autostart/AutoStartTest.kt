package pk.pakmap.autostart

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.pakmap.core.settings.DriveSettings

class AutoStartTest {

    private val on = DriveSettings(autoStart = true, autoStartOnWake = true)

    @Test
    fun `opens after boot and quick boot`() {
        for (a in AutoStart.BOOT_ACTIONS) assertTrue(a, AutoStart.shouldOpen(a, on))
    }

    @Test
    fun `opens on wake only when that is enabled`() {
        assertTrue(AutoStart.shouldOpen(AutoStart.WAKE_ACTION, on))
        assertFalse(AutoStart.shouldOpen(AutoStart.WAKE_ACTION, on.copy(autoStartOnWake = false)))
    }

    @Test
    fun `never opens when switched off or for other signals`() {
        val off = on.copy(autoStart = false)
        assertFalse(AutoStart.shouldOpen("android.intent.action.BOOT_COMPLETED", off))
        assertFalse(AutoStart.shouldOpen(AutoStart.WAKE_ACTION, off))
        assertFalse(AutoStart.shouldOpen("android.intent.action.TIME_SET", on))
        assertFalse(AutoStart.shouldOpen(null, on))
    }
}
