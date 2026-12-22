pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "PumpSetManagerPro"
include(":app")

// Glasmio is built from the vendored source in third_party/Glasmio instead of the Maven AAR, because the AAR ships
// the complete SF Symbols catalog (about 75 MB). The source build packages only the symbols this app uses
// (see glasmio.sfcompose.sourceRoots in gradle.properties).
// Needs NDK 27.1.12297006, CMake 3.22.1 and python3 on the build machine.
//   ./gradlew assembleRelease                       -> vendored source (default, small APK)
//   ./gradlew assembleRelease -Pglasmio.maven       -> published Maven AAR (full ~75 MB symbol catalog)
//   ./gradlew assembleRelease -Pglasmio.source=/path/to/Glasmio-0.1.7   -> another Glasmio checkout
if (!providers.gradleProperty("glasmio.maven").isPresent) {
    includeBuild(providers.gradleProperty("glasmio.source").orElse("third_party/Glasmio").get())
}
