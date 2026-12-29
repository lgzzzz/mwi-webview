import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val signingPropsFile = rootProject.file("keystore.properties")
val signingProps = Properties()
if (signingPropsFile.exists()) {
    signingPropsFile.inputStream().use { signingProps.load(it) }
}
val releaseStoreFile = rootProject.file(signingProps.getProperty("storeFile", "keystore/mwi-shell-release.jks"))

// Optional startup-log upload endpoint and ingest token. Keeping the token out
// of the repository lets builds without log.properties silently disable upload.
val logPropsFile = rootProject.file("log.properties")
val logProps = Properties()
if (logPropsFile.exists()) {
    logPropsFile.inputStream().use { logProps.load(it) }
}
val logUploadUrl = logProps.getProperty("uploadUrl", "").trim()
val logUploadToken = logProps.getProperty("uploadToken", "").trim()
val buildConfigString: (String) -> String = { value ->
    val escaped = buildString {
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append(String.format("\\u%04x", c.code)) else append(c)
            }
        }
    }
    "\"$escaped\""
}

// Signing material is kept out of the public repository. Without it, debug
// and unit tests fall back to Android's default debug key; release builds
// fail with an explicit message.
val missingSigningInputs = mutableListOf<String>()
if (!signingPropsFile.exists()) {
    missingSigningInputs += "keystore.properties"
}
if (!releaseStoreFile.exists()) {
    missingSigningInputs += "release keystore $releaseStoreFile"
}
if (signingPropsFile.exists()) {
    if (signingProps.getProperty("storePassword").isNullOrEmpty()) missingSigningInputs += "storePassword"
    if (signingProps.getProperty("keyAlias").isNullOrEmpty()) missingSigningInputs += "keyAlias"
    if (signingProps.getProperty("keyPassword").isNullOrEmpty()) missingSigningInputs += "keyPassword"
}
val hasReleaseSigning = missingSigningInputs.isEmpty()
val missingSigningMessage = "Release signing is not configured (missing: ${missingSigningInputs.joinToString(", ")}). " +
    "Restore keystore/mwi-shell-release.jks and keystore.properties from the private backup; see docs/SIGNING.md."

android {
    namespace = "com.lgz.mwishell"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.lgz.mwishell"
        minSdk = 26
        targetSdk = 35
        versionCode = 18
        versionName = "1.5.1"

        buildConfigField("String", "STARTUP_LOG_UPLOAD_URL", buildConfigString(logUploadUrl))
        buildConfigField("String", "STARTUP_LOG_UPLOAD_TOKEN", buildConfigString(logUploadToken))
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = releaseStoreFile
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // With the private signing material, use the same key as release
            // so debug can be installed over release (and vice versa) for
            // WebView remote debugging / QA. Without it, Android's default
            // debug signing config is used.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            // Do not minify: @JavascriptInterface methods and the userscript
            // bridge rely on stable names. Keep shrinking disabled as well.
            isMinifyEnabled = false
            isShrinkResources = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    // Business source is owned by runtime/engine. Do not let unrelated lint
    // findings block packaging; `./gradlew lint` can still be run separately.
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.google.material)
    implementation(libs.androidx.webkit)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
}

// Fail fast with a clear message when the release keystore material is missing.
tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease") {
        doFirst {
            if (!hasReleaseSigning) {
                throw GradleException(missingSigningMessage)
            }
        }
    }
}
