plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.pumpset.manager"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.pumpset.manager"
        minSdk = 31
        targetSdk = 37
        versionCode = 2
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones are arm64 / arm32; x86 builds only matter for emulators. This drops ~2 MB of native code.
        // Emulator/Chromebook build: ./gradlew assembleRelease -Pabis=arm64-v8a,armeabi-v7a,x86_64
        ndk {
            abiFilters += providers.gradleProperty("abis").orElse("arm64-v8a,armeabi-v7a").get()
                .split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // Only the languages the app is used in; library strings for every other locale are dropped.
    androidResources {
        localeFilters += setOf("en", "hi")
    }

    buildTypes {
        release {
            // R8 code shrinking + resource shrinking (the biggest saving: Glasmio pulls in large icon sets).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key so the release APK installs directly on a phone.
            // Use your own keystore before publishing to the Play Store.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/*.version",
            "/META-INF/DEPENDENCIES",
            "/kotlin-tooling-metadata.json",
            "/DebugProbesKt.bin",
        )
    }

    // The dependency-metadata blob is only useful for Play Store scanning; leave it out of the APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    // Glasmio 0.1.7: Liquid Glass UI framework (core, glass, ui, icons come in transitively).
    implementation("io.github.neoruaa.glasmio:glasmio-scaffold:0.1.7")
    implementation("io.github.neoruaa.glasmio:glasmio-icons:0.1.7")
    implementation("io.github.neoruaa.glasmio:glasmio-core:0.1.7")
    implementation("io.github.neoruaa.glasmio:glasmio-glass:0.1.7")
    implementation("io.github.neoruaa.glasmio:glasmio-ui:0.1.7")

    implementation("androidx.activity:activity-compose:1.13.0")
    // collectAsStateWithLifecycle + LocalLifecycleOwner: state collection and clocks stop while the app is in the background.
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    testImplementation("junit:junit:4.13.2")

    // Instrumented tests (database stress, backup/restore, PDF/CSV export) run on an emulator: ./gradlew connectedDebugAndroidTest
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
