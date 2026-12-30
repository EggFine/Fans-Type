plugins {
    alias(libs.plugins.android.library)
}

// The conversion engine. librime and its JNI bridge belong in this module, so that the keyboard never sees native code.
android {
    namespace = "com.eggfine.fanstype.engine"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 30
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
