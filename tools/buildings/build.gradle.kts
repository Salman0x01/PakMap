// PC-side tool: builds pakistan-buildings.map (an overlay map with building footprints that
// OpenStreetMap is missing) from Microsoft's Global ML Building Footprints (ODbL).
//   gradlew :tools:buildings:run --args="--base <pakistan.map> --footprints <dir> --out <pakistan-buildings.map>"
plugins {
    application
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(17)
}

application {
    mainClass.set("pk.pakmap.tools.buildings.BuildBuildingsMap")
    applicationDefaultJvmArgs = listOf("-Xmx16g")
}

dependencies {
    implementation(libs.vtm.core)            // read existing OSM buildings from the base map
    implementation(libs.osmosis.core)
    implementation(libs.osmosis.pbf)
    implementation(libs.osmpbf)              // PBF block writer used by OsmosisSerializer
    implementation(libs.mapsforge.map.writer)
}
