pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "PumpSetManagerPro"
include(":app")

// Optional: build Glasmio from source instead of Maven Central.
// Put the unzipped Glasmio-0.1.7 folder anywhere and run:
//   ./gradlew assembleDebug -Pglasmio.source=/path/to/Glasmio-0.1.7
// (needs NDK 27.1.12297006, CMake 3.22.1 and python3 on the machine).
providers.gradleProperty("glasmio.source").orNull?.let { includeBuild(it) }
