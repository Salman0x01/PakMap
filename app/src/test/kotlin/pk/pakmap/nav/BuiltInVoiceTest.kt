package pk.pakmap.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuiltInVoiceTest {

    private val voiceDir = listOf(File("src/main/assets/voice"), File("app/src/main/assets/voice")).first { it.isDirectory }

    @Test
    fun `clip name follows the generator's naming`() {
        assertEquals("speed_limit_70.ogg", BuiltInVoice.speedWarningClip(70))
    }

    @Test
    fun `every limit the settings allow has a clip`() {
        // Settings: speed limits 10-160 km/h in steps of 5 (SettingsActivity.limit, SettingsStore.LIMIT_RANGE).
        for (limit in 10..160 step 5) {
            val clip = File(voiceDir, BuiltInVoice.speedWarningClip(limit))
            assertTrue("missing $clip", clip.isFile && clip.length() > 1000)
        }
    }
}
