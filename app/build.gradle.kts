plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Same stable keystore used for the CI debug builds (see AGENTS.md); only set when its
// env vars are present (CI, via secrets) so a contributor's/crewmate's local build -- which
// has none of these -- is untouched.
val stableKeystorePath = System.getenv("ANDROID_DEBUG_KEYSTORE_PATH")
val stableKeystorePassword = System.getenv("ANDROID_DEBUG_KEYSTORE_PASSWORD")
val stableKeyAlias = System.getenv("ANDROID_DEBUG_KEY_ALIAS")
val stableKeyPassword = System.getenv("ANDROID_DEBUG_KEY_PASSWORD")
val hasStableKeystore = !stableKeystorePath.isNullOrBlank() &&
    !stableKeystorePassword.isNullOrBlank() &&
    !stableKeyAlias.isNullOrBlank() &&
    !stableKeyPassword.isNullOrBlank()

android {
    namespace = "org.castoff.control"
    compileSdk = 35

    signingConfigs {
        // AGP pre-populates "debug" with the auto-generated local debug key
        // (~/.android/debug.keystore). Only override it when the stable keystore's
        // env vars are actually set (CI, via secrets) so unset vars leave that
        // default -- and every contributor's/crewmate's local `assembleDebug` --
        // untouched.
        getByName("debug") {
            if (hasStableKeystore) {
                storeFile = file(stableKeystorePath!!)
                storePassword = stableKeystorePassword
                keyAlias = stableKeyAlias
                keyPassword = stableKeyPassword
            }
        }
        // Reuses the same stable keystore as "debug" above (this app isn't Play-Store-distributed,
        // so there's no separate release-signing identity to protect) so every release APK upgrades
        // in place over a debug install instead of needing an uninstall. Only created when the
        // keystore env vars are present; a local `assembleRelease` without them still produces an
        // unsigned APK, same as before this config existed.
        if (hasStableKeystore) {
            create("release") {
                storeFile = file(stableKeystorePath!!)
                storePassword = stableKeystorePassword
                keyAlias = stableKeyAlias
                keyPassword = stableKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "org.castoff.control"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasStableKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")

    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
