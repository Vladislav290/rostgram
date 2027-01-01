import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// keys.properties is on the owner's computer only; on GitHub the same values come from the secrets.
val own = Properties().apply {
    rootProject.file("keys.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun secret(name: String): String = own.getProperty(name) ?: providers.environmentVariable(name).orNull ?: ""

android {
    namespace = "io.github.rostgram"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.rostgram"
        minSdk = 31
        targetSdk = 36
        versionCode = 5
        versionName = "2.1.0"
        buildConfigField("int", "API_ID", secret("API_ID").ifEmpty { "0" })
        buildConfigField("String", "API_HASH", "\"${secret("API_HASH")}\"")
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        create("own") {
            val store = secret("STORE_FILE")
            if (store.isNotEmpty()) {
                storeFile = rootProject.file(store)
                storePassword = secret("STORE_PASSWORD")
                keyAlias = secret("KEY_ALIAS")
                keyPassword = secret("STORE_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (secret("STORE_FILE").isEmpty()) "debug" else "own")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        // The usual checks still run on debug; they must not stop a release over a warning.
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // Snowflake and lyrebird are programs, Android starts them only from unpacked files.
        jniLibs.useLegacyPackaging = true
        resources.excludes += "META-INF/**"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.systemProperty("shots", rootProject.file("shots").absolutePath)
            it.systemProperty("rost", rootProject.file("rust/target/debug/${System.mapLibraryName("rost")}").absolutePath)
            it.maxHeapSize = "1500m"
            it.testLogging.showStandardStreams = true
        }
    }
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
        )
    }
}

dependencies {
    implementation(project(":tdlib"))

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("com.airbnb.android:lottie-compose:6.7.1")
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-ui:1.11.2")
    implementation("com.google.zxing:core:3.6.0")

    // The plan of phone numbers of all countries, read on the phone itself
    implementation("com.googlecode.libphonenumber:libphonenumber:9.0.46")
    implementation("com.googlecode.libphonenumber:geocoder:3.46")
    implementation("com.googlecode.libphonenumber:carrier:2.46")

    // Calls: tgcalls over WebRTC
    implementation("io.github.pytgcalls:ntgcalls:3.0.7")
    // Tor of the Guardian Project
    implementation("info.guardianproject:tor-android:0.4.9.18.1")

    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
