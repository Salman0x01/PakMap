// Validates the generated map themes with VTM's real theme parser (runs in `gradlew check`),
// so a broken theme fails the build instead of reaching the car.
plugins {
    `java-library`
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

dependencies {
    testImplementation(libs.vtm.core)
    testImplementation(libs.vtm.desktop) // AWT canvas backend so text/symbol styles can be built
    testImplementation(libs.kxml2)
    testImplementation(libs.junit)
}

tasks.test {
    systemProperty("themes.dir", rootProject.file("feature/map/src/main/assets/themes").absolutePath)
    inputs.dir(rootProject.file("feature/map/src/main/assets/themes"))
}
