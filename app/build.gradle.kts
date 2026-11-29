plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.martin.snippets"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.martin.snippets"
        minSdk = 26
        targetSdk = 34
        versionCode = 16
        versionName = "0.16"
    }

    // Fixed signing key so every build installs over the last one (no uninstall needed).
    signingConfigs {
        getByName("debug") {
            storeFile = file("fastkeys.keystore")
            storePassword = "REMOVED"
            keyAlias = "fastkeys"
            keyPassword = "REMOVED"
        }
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
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
}
