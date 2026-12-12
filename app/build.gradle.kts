plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.passkeyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.passkeyboard"
        minSdk = 30          // inline autofill suggestions for keyboards need Android 11+
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Builds the style bundle that autofill services (Google Password Manager) use to draw suggestion chips.
    implementation("androidx.autofill:autofill:1.1.0")
}
