import java.util.Properties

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
        versionCode = 21
        versionName = "0.21"
    }

    // Release signing key. Read from local.properties (fastkeys.storeFile, fastkeys.storePassword,
    // fastkeys.keyAlias, fastkeys.keyPassword) or the FASTKEYS_* environment variables (set from
    // GitHub Actions secrets in CI). The key itself is never committed. If none is set, builds fall
    // back to the standard debug key.
    val localProps = Properties().apply {
        val lp = rootProject.file("local.properties")
        if (lp.exists()) lp.inputStream().use { load(it) }
    }
    fun signingValue(prop: String, env: String): String? =
        (localProps.getProperty(prop) ?: System.getenv(env))?.takeIf { it.isNotBlank() }
    val fkStoreFile = signingValue("fastkeys.storeFile", "FASTKEYS_STORE_FILE")
    val fkStorePassword = signingValue("fastkeys.storePassword", "FASTKEYS_STORE_PASSWORD")
    val fkKeyAlias = signingValue("fastkeys.keyAlias", "FASTKEYS_KEY_ALIAS")
    val fkKeyPassword = signingValue("fastkeys.keyPassword", "FASTKEYS_KEY_PASSWORD")
    val hasFixedKey = listOf(fkStoreFile, fkStorePassword, fkKeyAlias, fkKeyPassword).all { it != null }

    signingConfigs {
        create("fixed") {
            if (hasFixedKey) {
                storeFile = file(fkStoreFile!!)
                storePassword = fkStorePassword
                keyAlias = fkKeyAlias
                keyPassword = fkKeyPassword
            }
        }
    }

    buildTypes {
        // Fixed key on every build so updates install over the last one (no uninstall needed).
        debug {
            if (hasFixedKey) signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            isMinifyEnabled = false
            if (hasFixedKey) signingConfig = signingConfigs.getByName("fixed")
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
