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
    implementation(libs.vtm.mvt)
    implementation(libs.vtm.http)
    testImplementation(libs.orgjson) // TileJSON parsing (Android has org.json built in)
}
