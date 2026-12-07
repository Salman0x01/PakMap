plugins {
    alias(libs.plugins.pakmap.android.library)
}

android {
    namespace = "pk.pakmap.feature.map"
}

dependencies {
    api(project(":core:location"))
    api(libs.vtm.core)
    api(libs.vtm.android)
    implementation(libs.vtm.themes)
}
