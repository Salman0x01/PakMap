import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import javax.inject.Inject

/**
 * VTM ships its native renderer helper (libvtm-jni.so) as classifier jars.
 * This plugin extracts them into a generated jniLibs folder for the app.
 */
class VtmNativesConventionPlugin : Plugin<Project> {

    override fun apply(target: Project) = with(target) {
        val vtmVersion = extensions.getByType<VersionCatalogsExtension>()
            .named("libs").findVersion("vtm").get().requiredVersion

        val natives = configurations.create("vtmNatives") {
            isCanBeConsumed = false
            isTransitive = false
        }
        ABIS.forEach { abi ->
            dependencies.add(natives.name, "org.mapsforge:vtm-android:$vtmVersion:natives-$abi")
        }

        val extract = tasks.register<ExtractVtmNatives>("extractVtmNatives") {
            nativeJars.from(natives)
        }

        extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant ->
            variant.sources.jniLibs?.addGeneratedSourceDirectory(extract, ExtractVtmNatives::outputDir)
        }
    }

    private companion object {
        /** Head units are ARM (32/64-bit); x86_64 is for the PC emulator. */
        val ABIS = listOf("armeabi-v7a", "arm64-v8a", "x86_64")
    }
}

abstract class ExtractVtmNatives : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val nativeJars: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val fs: FileSystemOperations

    @get:Inject
    abstract val archives: ArchiveOperations

    @TaskAction
    fun extract() {
        fs.sync {
            into(outputDir)
            includeEmptyDirs = false
            nativeJars.files.forEach { jar ->
                from(archives.zipTree(jar)) {
                    include("lib/**/*.so")
                    eachFile { path = path.removePrefix("lib/") }
                }
            }
        }
    }
}
