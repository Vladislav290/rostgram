plugins {
    id("com.android.library")
}

// TDLib itself: the Java side and the libraries are put here by tools/get-tdlib.ps1.
android {
    namespace = "org.drinkless.tdlib"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 31
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
}
