pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // BRouter is only published on JitPack. Restrict it to that group so nothing
        // else can ever be resolved from there (supply-chain safety).
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeGroup("com.github.abrensch.brouter") }
        }
    }
}

rootProject.name = "PakMap"

include(":app")
include(":core:location")
include(":core:database")
include(":core:storage")
include(":core:settings")
include(":feature:map")
include(":feature:navigation")
include(":feature:search")
include(":feature:logbook")
include(":tools:search-index")
include(":tools:theme-check")
include(":tools:buildings")
