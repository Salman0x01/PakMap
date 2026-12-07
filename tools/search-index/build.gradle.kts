// PC-side tool: builds the offline search database (SQLite FTS4) from a mapsforge .map file.
//   gradlew :tools:search-index:run --args="<input.map> <output.db>"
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
}
