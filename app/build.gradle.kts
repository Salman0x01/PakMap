import java.util.Properties

plugins {
    alias(libs.plugins.pakmap.android.application)
    alias(libs.plugins.pakmap.vtm.natives)
}

// Release signing values live OUTSIDE the repo in keystore.properties (git-ignored).
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "pk.pakmap"

    defaultConfig {
        applicationId = "pk.pakmap"
        versionCode = 23
        versionName = "0.7.1"
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        // Lets us use java.time etc. safely on Android 6.
        isCoreLibraryDesugaringEnabled = true
    }

    packaging {
        // VTM's assets (shaders, themes) travel as Java resources; drop only jar metadata.
        resources.excludes += listOf("META-INF/*.version", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(project(":core:location"))
    implementation(project(":core:database"))
    implementation(project(":core:storage"))
    implementation(project(":core:settings"))
    implementation(project(":feature:map"))
    implementation(project(":feature:navigation"))
    implementation(project(":feature:search"))
    implementation(project(":feature:logbook"))

    testImplementation(libs.junit)
}
