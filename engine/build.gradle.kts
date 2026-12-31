plugins {
    alias(libs.plugins.android.library)
}

// The conversion engine: librime, its JNI bridge and the dictionary, so that the keyboard never sees native code.
android {
    namespace = "com.eggfine.fanstype.engine"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 30
        consumerProguardFiles("consumer-rules.pro")
    }

    // Built separately by native/build.sh, so that everyday builds need neither the NDK nor the 90 MB of sources
    sourceSets.named("main") {
        jniLibs.directories.add("native/out/jniLibs")
        assets.directories.add("native/out/assets")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation(libs.junit)
}

val nativeVersion = layout.projectDirectory.file("native/out/assets/rime/version.txt").asFile
val checkNative = tasks.register("checkNative") {
    val file = nativeVersion
    doLast {
        check(file.exists()) { "librime and the dictionary are missing. Build them first: engine/native/build.sh" }
    }
}
tasks.named("preBuild") { dependsOn(checkNative) }
