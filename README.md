# PumpSet Manager Pro

Offline native Android app for pump-set operators, built with Kotlin, Jetpack Compose and the
Glasmio 0.1.7 Liquid Glass framework.

Customers, live pump timer, time calculator, bills (PDF / print / WhatsApp), payments, expenses,
oil stock, reports (PDF / CSV) and JSON backup / restore. Every screen has its own background
(16 lightweight 720x1280 WebP images, 40-90 KB each, in `app/src/main/res/drawable-nodpi`), with adaptive dark overlays for readability.

## Build

Needs JDK 21 and Android SDK platform 37.1.

```
sdkmanager 'platforms;android-37.1'
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. In Android Studio, open the folder and press Run.
Glasmio is downloaded from Maven Central (`io.github.neoruaa.glasmio:*:0.1.7`).
To build Glasmio from source instead, add `-Pglasmio.source=/path/to/Glasmio-0.1.7`
(needs NDK 27.1.12297006, CMake 3.22.1 and python3).

`.github/workflows/build.yml` builds the APK on GitHub Actions and uploads it as an artifact.

## Layout

- `core/` pure Kotlin: money, time, billing, stats, reports, JSON, bill text (JVM unit-tested)
- `data/` models, SQLite database (platform `SQLiteOpenHelper`), repository, backup codec
- `export/` bill and report PDF, share and print helpers
- `ui/` Glasmio screens, navigation, backgrounds, charts, effects

## Notes

- Money is stored as integer paise, so there is no rounding drift.
- Storage uses platform SQLite instead of Room, so the build needs no annotation processor.
- Unit tests: `./gradlew testDebugUnitTest`.
