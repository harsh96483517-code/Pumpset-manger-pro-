# Glasmio 0.1.7 (vendored source)

Unmodified Glasmio 0.1.7 source from https://github.com/NEORUAA/Glasmio (Apache License 2.0, see LICENSE and
THIRD_PARTY_NOTICES.md), copied here so the build can prune the SF Symbols catalog.

Why: the published Maven AAR ships the entire SF Symbols catalog (about 75 MB of assets). Building Glasmio from
source lets its packager keep only the symbols that this app and Glasmio's components actually use
(`glasmio.sfcompose.sourceRoots` in the root `gradle.properties`), which shrinks the APK by tens of megabytes.

Only change versus upstream: `settings.gradle.kts` no longer includes the `:sample` module (not shipped here).
Needs NDK 27.1.12297006, CMake 3.22.1 and python3 on the build machine.
