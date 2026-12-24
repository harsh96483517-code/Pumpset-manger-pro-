# PumpSet Manager Pro

Offline native Android app for pump-set operators, built with Kotlin, Jetpack Compose and the
Glasmio 0.1.7 Liquid Glass framework.

Customers, live pump timer, time calculator, bills (PDF / print / WhatsApp), payments, expenses,
oil stock, reports (PDF / CSV) and JSON backup / restore. Every screen has its own background
(16 lightweight 720x1280 WebP images, 40-90 KB each, in `app/src/main/res/drawable-nodpi`), with adaptive dark overlays for readability.

## Build

Needs JDK 21, Android SDK platform 37.1, NDK 27.1.12297006, CMake 3.22.1 and python3.

```
sdkmanager 'platforms;android-37.1' 'ndk;27.1.12297006' 'cmake;3.22.1'
./gradlew assembleRelease     # R8 + resource shrinking, about 10 MB
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/release/` (signed with the debug key so it installs directly; use your
own keystore before publishing). In Android Studio, open the folder and press Run.

`.github/workflows/build.yml` runs the unit tests, builds the release APK, checks that no image in it is larger than
1920 px, prints a size breakdown (with the change since the previous release), and (non-blocking) installs the release build on an emulator to walk every tab.

### Why the APK is small

- **Glasmio is built from source** (`third_party/Glasmio`, Apache-2.0). The published AAR ships the entire SF Symbols
  catalog (about 75 MB). The source build packs only the symbols that appear in `app/src/main` and in Glasmio's own
  components (`glasmio.sfcompose.sourceRoots`). If you ever build an icon name at runtime, add it to
  `glasmio.sfcompose.keep` in `gradle.properties`. `-Pglasmio.maven` switches back to the Maven AAR.
- **Backgrounds**: 16 WebP images at 720x1280 (40-90 KB each). The logo and launcher icon are vector XML, so they cost a few KB.
- R8 code shrinking, resource shrinking, only `en`/`hi` library strings, arm64-v8a + armeabi-v7a native libraries.
  For an emulator/Chromebook build use `-Pabis=arm64-v8a,armeabi-v7a,x86_64`.

## Performance

- **Performance mode** (Settings > Performance): Auto, High quality, Balanced or Performance. Auto picks a level from the
  device (RAM, low-RAM flag, battery saver) and you can override it. High keeps the full Liquid Glass look (refraction,
  translucent panels, animated bubbles, parallax). Balanced turns off refraction and halves the ambient animation.
  Performance uses solid panels, a static background and lower-memory images. Stored in app preferences only, never in
  the database or the backup.
- Database work runs off the main thread; a write re-reads only the tables it touched (10x faster
  for a payment on a 20,000-record database). The schema is unchanged (version 1): extra indexes were measured and did
  not speed up the full-table reads, so none were added and existing databases are never touched.
- Timers show an anchored clock (wall clock at start + monotonic time since), tick only while the screen is visible and
  update only the text that shows the time. Saved sessions, bills and the JSON backup still use wall-clock times.
- Heavy dashboard / customer / report calculations run on a background dispatcher for large databases.
- Tests: `./gradlew testDebugUnitTest` (JVM). `ci/instrumented.sh` runs the emulator tests in
  `app/src/androidTest` (opening a previous-version database, concurrency, backup round trip, PDF/CSV, 20,000-record timings) and
  `ci/perf_compare.sh` compares two APKs on an emulator (cold start, frame stats, memory, idle CPU). Both run in CI.
  Emulator numbers are indicative; always check on a real phone.

## Branding

The logo and launcher icon come from one geometry in `branding/make_logo.py`. Running it regenerates the vector
drawables (`ic_logo_mark`, `ic_launcher_foreground`, `ic_launcher_monochrome`), the colours in `values/brand_colors.xml`
and the SVGs in `branding/`. The adaptive icon keeps the mark inside the 66 dp safe zone and has a themed
(monochrome) layer for Android 13+.

## Layout

- `core/` pure Kotlin: money, time, billing, stats, reports, JSON, bill text (JVM unit-tested)
- `data/` models, SQLite database (platform `SQLiteOpenHelper`), repository, backup codec
- `export/` bill and report PDF, share and print helpers
- `ui/` Glasmio screens, navigation, backgrounds, charts, effects

## Notes

- Money is stored as integer paise, so there is no rounding drift.
- Storage uses platform SQLite instead of Room, so the build needs no annotation processor.
- Unit tests: `./gradlew testDebugUnitTest`.
