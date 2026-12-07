plugins {
    alias(libs.plugins.pakmap.android.library)
}

android {
    namespace = "pk.pakmap.feature.logbook"
}

dependencies {
    implementation(project(":core:location"))
    api(project(":core:database"))
}
