plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.localintercom.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.localintercom.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 7
        versionName = "0.2.5"
    }

    // Release signing credentials come from the environment (CI secrets or a
    // local shell), never from the repository. Without them the release
    // build stays unsigned and only the debug build is installable.
    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("MGONAIR_KEYSTORE_PATH")
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("MGONAIR_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MGONAIR_KEY_ALIAS") ?: "mgonair"
                keyPassword = System.getenv("MGONAIR_KEY_PASSWORD")
                    ?: System.getenv("MGONAIR_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 stays off until a release build has been device-tested with
            // it; WebRTC/Ktor reflection rules need validation first.
            isMinifyEnabled = false
            isShrinkResources = false
            if (!System.getenv("MGONAIR_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.websockets)
    implementation(libs.webrtc.android)
    implementation(libs.zxing.core)
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation(libs.junit)
}
