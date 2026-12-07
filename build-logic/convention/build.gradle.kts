plugins {
    `kotlin-dsl`
}

group = "pk.pakmap.buildlogic"

dependencies {
    compileOnly(libs.android.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "pakmap.android.application"
            implementationClass = "AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "pakmap.android.library"
            implementationClass = "AndroidLibraryConventionPlugin"
        }
        register("vtmNatives") {
            id = "pakmap.vtm.natives"
            implementationClass = "VtmNativesConventionPlugin"
        }
    }
}
