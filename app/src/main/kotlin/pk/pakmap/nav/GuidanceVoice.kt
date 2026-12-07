package pk.pakmap.nav

import pk.pakmap.feature.navigation.Announcer
import pk.pakmap.feature.navigation.Speaker

/**
 * Navigation's voice channel. Separate from speed warnings, so "voice guidance off" or the
 * mute button silence directions without silencing safety warnings (and vice versa).
 */
class GuidanceVoice(private val speaker: Speaker) : Announcer {
    /** From settings: voice guidance on/off. */
    var enabled = true

    override var isMuted = false

    override fun say(text: String) {
        if (enabled && !isMuted) speaker.say(text)
    }
}
