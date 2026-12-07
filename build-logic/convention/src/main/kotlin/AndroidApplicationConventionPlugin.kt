import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")

        extensions.configure<ApplicationExtension> {
            compileSdk = PakMapSdk.COMPILE
            defaultConfig {
                minSdk = PakMapSdk.MIN
                targetSdk = PakMapSdk.TARGET
            }
            compileOptions {
                sourceCompatibility = PakMapSdk.JAVA
                targetCompatibility = PakMapSdk.JAVA
            }
            lint {
                abortOnError = true
                checkDependencies = true
                error += PakMapSdk.LINT_ERRORS
            }
        }
    }
}
