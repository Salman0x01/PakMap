import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")

        extensions.configure<LibraryExtension> {
            compileSdk = PakMapSdk.COMPILE
            defaultConfig {
                minSdk = PakMapSdk.MIN
            }
            compileOptions {
                sourceCompatibility = PakMapSdk.JAVA
                targetCompatibility = PakMapSdk.JAVA
            }
            lint {
                abortOnError = true
                error += PakMapSdk.LINT_ERRORS
            }
        }

        val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
        dependencies {
            add("testImplementation", libs.findLibrary("junit").get())
        }
    }
}
