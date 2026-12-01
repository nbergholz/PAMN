plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
}

// Windows MAX_PATH workaround -----------------------------------------------
// This repository lives inside a folder whose name is ~170 chars long and
// contains Spanish accents. With it, the compiled unit-test classes end up
// at ~300 chars, over the 260-char Windows limit, so the Gradle test worker
// cannot load them (ClassNotFoundException) even though they exist.
// When the project path is long (its own length plus the ~130 chars that
// the build internals add must stay below 260), build outputs are redirected
// to a short path in the user's temp directory. Short paths (e.g. teammates'
// machines) keep the default build/ directory.
val isPathTooLong = rootProject.projectDir.absolutePath.length > 140
if (isPathTooLong) {
    layout.buildDirectory = file(
        "${System.getProperty("java.io.tmpdir").trimEnd('\\')}/pamn-build/app"
    )
}
// -----------------------------------------------------------------------------

android {
    namespace = "com.ulpgc.tripping"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.ulpgc.tripping"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Crash reports go to Firebase Crashlytics (read by the manifest).
        manifestPlaceholders["crashlyticsEnabled"] = true
    }

    // The language can be changed inside the app (Settings), so every
    // language must ship in the base APK: Play would otherwise install only
    // the phone's language from an app bundle.
    bundle {
        language {
            enableSplit = false
        }
    }

    buildTypes {
        debug {
            // Crashes while developing and testing stay out of the dashboard.
            manifestPlaceholders["crashlyticsEnabled"] = false
        }
        release {
            // R8 optimizes the whole app (the default package scope "**").
            // Do not limit it with packageScope: R8's partial mode moved
            // kotlin.text.StringsKt__StringBuilderKt out of its package while
            // its package-private superclass stayed, and the release build
            // crashed on start with an IllegalAccessError.
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.maplibre.android)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.crashlytics)
    implementation(libs.kotlinx.coroutines.play.services)
    testImplementation(libs.junit)
    // Real org.json for unit tests (android.jar only ships empty stubs).
    testImplementation(libs.org.json)
    // Dispatchers.setMain for ViewModels that launch coroutines.
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}