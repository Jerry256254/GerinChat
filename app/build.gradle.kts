import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// UnifiedPush and AndroidX Security Crypto must share the Android Tink artifact.
// Without this substitution D8 sees duplicate classes from tink and tink-android.
configurations.configureEach {
    val tinkAndroid = "com.google.crypto.tink:tink-android:1.23.0"
    resolutionStrategy {
        force(tinkAndroid)
        dependencySubstitution {
            substitute(module("com.google.crypto.tink:tink")).using(module(tinkAndroid))
        }
    }
}

android {
    namespace = "cz.kuclab.hertzchat"
    compileSdk = 34
    // Pin the side-by-side NDK so AGP can find llvm-strip for every ABI.
    // Without this, stripDebugSymbols silently packages unstripped JNI libs.
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = "cz.kuclab.gerinchat"
        minSdk = 26
        targetSdk = 34
        versionCode = 80
        versionName = "0.46.27"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Real phones are effectively all arm64-v8a today; keep armeabi-v7a
            // for older devices and x86_64 for emulators. Skip 32-bit x86 - it's
            // only relevant to very old emulator images, not real hardware.
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64")
        }
    }

    // Deliberately NOT split per-ABI: picking the wrong one of several
    // per-architecture APKs from a release page is confusing, and installing
    // a mismatched one means its native libs (I2P/libsignal/SQLCipher)
    // are simply missing, which crashes the app immediately on launch. One
    // universal APK that works on every device is worth the larger download.
    val releaseKeystorePath = file("../keystore/hertzchat-release.jks")
    val localProperties = Properties().apply {
        val propertiesFile = rootProject.file("local.properties")
        if (propertiesFile.exists()) propertiesFile.inputStream().use { load(it) }
    }
    // Never commit signing secrets. Prefer HERTZ_KEYSTORE_PASSWORD in the
    // environment or Gradle properties; local.properties is gitignored too.
    val releaseKeystorePassword = providers.environmentVariable("HERTZ_KEYSTORE_PASSWORD").orNull
        ?: providers.gradleProperty("HERTZ_KEYSTORE_PASSWORD").orNull
        ?: localProperties.getProperty("hertz.keystore.password")
    signingConfigs {
        if (releaseKeystorePath.exists() && !releaseKeystorePassword.isNullOrBlank()) {
            create("release") {
                storeFile = releaseKeystorePath
                storePassword = releaseKeystorePassword
                keyAlias = "hertzchat"
                keyPassword = releaseKeystorePassword
            }
        }
    }

    // Debug/test builds must work without signing secrets, but a release task
    // must never produce a silently unsigned APK.
    tasks.configureEach {
        val releasePackaging = name.equals("assembleRelease", ignoreCase = true) ||
            name.equals("bundleRelease", ignoreCase = true) ||
            name.equals("installRelease", ignoreCase = true) ||
            (name.startsWith("package") && name.contains("Release", ignoreCase = true))
        if (releasePackaging) {
            doFirst {
                require(releaseKeystorePath.exists()) {
                    "Release keystore is missing: ${releaseKeystorePath.absolutePath}"
                }
                require(!releaseKeystorePassword.isNullOrBlank()) {
                    "Set HERTZ_KEYSTORE_PASSWORD (environment/Gradle property) or " +
                        "hertz.keystore.password in the gitignored local.properties."
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseKeystorePath.exists() && !releaseKeystorePassword.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // I2P's jars carry duplicate licensing/service-loader metadata across modules.
            excludes += "META-INF/LICENSE*"
            pickFirsts += "META-INF/services/net.i2p.util.EventDispatcher"
            // Belt and suspenders: desktop-only natives must never end up in the APK again
            // (the dropped libsignal-client jar used to drag in ~130 MB of these).
            excludes += "**/*.dylib"
            excludes += "**/*.dll"
        }
        jniLibs {
            // libsignal ships a *_testing variant of its native lib that's
            // only for the library's own test suite - it's dead weight
            // (tens of MB per ABI) in a shipped app and pulls in nothing we use.
            excludes += "**/libsignal_jni_testing.so"
        }
    }
}

// Keep AGP's package tasks and their incremental state intact. Deleting the
// previous APK in doFirst made incremental packaging emit only changed DEX files
// and omit the manifest/resources. Publication builds use `clean` instead, then
// verify the actual ZIP entries and signature before anything is uploaded.

dependencies {
    // Core / Compose
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // DI
    implementation("com.google.dagger:hilt-android:2.56.2")
    ksp("com.google.dagger:hilt-android-compiler:2.56.2")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // Local persistence (contacts, messages, settings - all on-device only)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Local database is encrypted at rest (SQLCipher) - even the on-device
    // copy of messages/keys is unreadable without the Keystore-protected passphrase.
    implementation("net.zetetic:android-database-sqlcipher:4.5.4")
    implementation("androidx.sqlite:sqlite:2.4.0")

    // Serialization / coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Native Gerin channel: bounded REST, multipart uploads and cancellable SSE.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Event-driven Google-free push. The distributor owns the long-lived connection.
    implementation("org.unifiedpush.android:connector:3.3.5")

    // P2P transport: an embedded I2P router. No server of ours is involved at
    // any point - two devices find and reach each other directly over the
    // public I2P network (free, no account, no registration), which also
    // solves NAT traversal and hides both parties' real IP addresses from
    // each other. See network/i2p/I2pTransport.kt.
    //
    // Unlike the Tor daemon this replaces, the I2P router is a plain Java
    // class run in-process (new Router(...).runRouter()) rather than a
    // separate executable launched via ProcessBuilder - Android 10+'s
    // restrictions on executing arbitrary binaries as subprocesses (which
    // broke Tor on real hardware: java.io.IOException naming the extracted
    // libtor.so path, with no workaround from application code) don't apply
    // here. Its one native library (libjbigi.so, a modular-exponentiation
    // accelerator bundled inside net.i2p.android:client) is a normal JNI
    // library loaded in-process, the same mechanism already used successfully
    // for SQLCipher and libsignal in this app - not a subprocess.
    implementation("net.i2p:i2p:2.7.0")
    implementation("net.i2p:router:2.7.0")
    implementation("net.i2p.client:mstreaming:2.7.0")
    implementation("net.i2p.client:streaming:2.7.0")
    implementation("net.i2p.android:client:0.9.49")

    // Local retry queue for messages to a contact who's currently unreachable,
    // and a periodic safety-net that restarts the P2P foreground service if
    // Android ever killed it.
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")

    // End-to-end encryption: Signal Protocol (X3DH + Double Ratchet).
    // The Android artifact only - the JVM libsignal-client jar was dropped on purpose:
    // every org.signal import in this app is org.signal.libsignal.protocol.*, which the
    // Android artifact fully covers, while the JVM jar dragged ~130 MB of desktop-only
    // natives (.dylib/.dll) and duplicate classes into the APK.
    implementation("org.signal:libsignal-android:0.86.5")

    // QR code (device migration, contact/identity sharing)
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")

    // Frosted-glass blur behind the floating bars (Haze). Pinned to 0.7.3:
    // it is built against Compose UI 1.6.x, exactly matching this app's BOM
    // (newer Haze needs Compose 1.7+ and would crash at runtime here).
    implementation("dev.chrisbanes.haze:haze:0.7.3")

    // Media: image loading/playback
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("androidx.media3:media3-exoplayer:1.4.0")
    implementation("androidx.media3:media3-ui:1.4.0")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
