plugins {
    alias(libs.plugins.pakmap.android.library)
}

android {
    namespace = "pk.pakmap.feature.navigation"
}

dependencies {
    api(project(":core:location"))

    // BRouter: offline routing engine (pure Java, MIT).
    implementation(libs.brouter.core)
    implementation(libs.brouter.mapaccess)
    implementation(libs.brouter.expressions)
    implementation(libs.brouter.codec)
    implementation(libs.brouter.util)

    // Android ships org.json; JVM unit tests need a real implementation.
    testImplementation(libs.orgjson)
}
