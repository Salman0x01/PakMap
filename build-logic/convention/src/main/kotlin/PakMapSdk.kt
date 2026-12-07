import org.gradle.api.JavaVersion

/** Android SDK levels shared by every module. */
internal object PakMapSdk {
    const val COMPILE = 37
    const val TARGET = 36

    /** Android 6.0 Marshmallow — the Civic head unit. Never raise this. */
    const val MIN = 23

    val JAVA = JavaVersion.VERSION_17

    /** Lint checks that must fail the build (calling APIs newer than Android 6). */
    val LINT_ERRORS = listOf("NewApi", "InlinedApi")
}
