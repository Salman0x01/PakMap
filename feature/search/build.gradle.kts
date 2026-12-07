plugins {
    alias(libs.plugins.pakmap.android.library)
}

android {
    namespace = "pk.pakmap.feature.search"
}

dependencies {
    api(project(":core:location"))
}
