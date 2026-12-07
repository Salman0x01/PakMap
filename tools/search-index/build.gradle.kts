// PC-side tool: builds the offline search database (SQLite FTS4) from a mapsforge .map file,
// optionally merging extra places (Overture, tools/places/fetch_overture_places.py).
//   gradlew :tools:search-index:run --args="<input.map> <output.db> [--places <places.csv.gz>]"
plugins {
    application
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

application {
    mainClass.set("pk.pakmap.tools.search.BuildSearchIndex")
    applicationDefaultJvmArgs = listOf("-Xmx2g")
}

dependencies {
    implementation(libs.vtm.core)
    implementation(libs.sqlite.jdbc)
    testImplementation(libs.junit)
}

// Relative paths in --args are resolved from the project root, as the docs show them.
tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}
