package pk.pakmap.autostart

import pk.pakmap.core.settings.DriveSettings

/**
 * When PakMap opens by itself. Head units "start" in two ways: a real boot, or waking from
 * standby when the ignition comes on (many units, e.g. the Faurecia-Coagent CA9001, sleep
 * instead of shutting down — no boot signal then, only the screen coming back).
 */
object AutoStart {

    /** Android's boot-finished signal, plus the "quick boot" variants some vendors send instead. */
    val BOOT_ACTIONS = setOf(
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.QUICKBOOT_POWERON",
        "com.htc.intent.action.QUICKBOOT_POWERON",
    )

    /** Screen back on and unlocked — on a head unit this is the car waking up. */
    const val WAKE_ACTION = "android.intent.action.USER_PRESENT"

    /** True if PakMap should open for the system signal [action] with these settings. */
    fun shouldOpen(action: String?, s: DriveSettings): Boolean = when {
        !s.autoStart -> false
        action in BOOT_ACTIONS -> true
        action == WAKE_ACTION -> s.autoStartOnWake
        else -> false
    }
}
