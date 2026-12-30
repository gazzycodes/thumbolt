plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "com.urujlabs.thumbolt"
    compileSdk = 35
    defaultConfig {
        // Tests also build it under another name, to see everything move from one to the other.
        applicationId = (project.findProperty("appId") as String?) ?: "com.urujlabs.thumbolt"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("buildNumber") as String?)?.toInt() ?: 1
        versionName = "0.$versionCode"
        testInstrumentationRunner = "com.urujlabs.thumbolt.E2e"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Only so that tests can install it. The file people get is signed again, with a key that is never in this repository.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    // The tests run against the very same build that goes on phones.
    testBuildType = "release"
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = false }
    testOptions { unitTests.isIncludeAndroidResources = true }
    packaging { resources.excludes += setOf("META-INF/**", "kotlin/**", "DebugProbesKt.bin") }
    // Only one question: does anything here need a newer Android than the oldest one it installs on?
    lint { checkReleaseBuilds = false; checkOnly += setOf("NewApi", "InlinedApi"); fatal += "NewApi"; abortOnError = true; textReport = true }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

// The problem recorder is only for versions that are being tried out. A version for a store has to switch it off first.
if (project.hasProperty("store")) require("const val RECORDER = false" in file("src/main/kotlin/com/urujlabs/thumbolt/core/Trace.kt").readText()) { "Set RECORDER to false in core/Trace.kt before building for a store" }

// The app itself uses nothing but Android and Kotlin.
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
