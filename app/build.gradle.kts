import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rustyfiles.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rustyfiles.android"
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "0.1.0"
    }

    // A real release key, read from environment variables (CI) or from a local
    // keystore.properties (your machine) so release builds are always signed the
    // same way. Without this, every CI run would sign with a fresh debug key and
    // installing an update over an older one would fail with "App not installed".
    // Falls back to the debug key only when neither is present, so the project
    // still builds out of the box — but such a build can never receive an update
    // signed with the real key, and the self-updater will refuse to install over it.
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun secret(propKey: String, envKey: String): String? =
        keystoreProps.getProperty(propKey) ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

    val storeFilePath = secret("storeFile", "RELEASE_KEYSTORE_PATH")
    val hasReleaseKey = storeFilePath != null && rootProject.file(storeFilePath).exists()

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(storeFilePath!!)
                storePassword = secret("storePassword", "RELEASE_KEYSTORE_PASSWORD")
                keyAlias = secret("keyAlias", "RELEASE_KEY_ALIAS")
                keyPassword = secret("keyPassword", "RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // smaller code and faster start-up on slow phones
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
            buildConfigField("boolean", "STABLE_SIGNING", hasReleaseKey.toString())
        }
        debug {
            buildConfigField("boolean", "STABLE_SIGNING", "false")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }

    // one APK per processor, so a phone downloads only its own (most slow phones are armeabi-v7a
    // or arm64-v8a), and a universal one that installs anywhere
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    sourceSets["main"].java.srcDir("src/main/generated")
    sourceSets["main"].jniLibs.srcDir("src/main/jniLibs")

    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")
    // the player of the viewer (video and music)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    // UniFFI's Kotlin bindings talk to the Rust library through JNA
    implementation("net.java.dev.jna:jna:5.14.0@aar")
}
