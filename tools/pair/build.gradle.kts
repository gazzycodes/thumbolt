plugins { id("com.android.application") }

android {
    namespace = "com.urujlabs.thumbolt.pairtest"
    compileSdk = 35
    defaultConfig { applicationId = "com.urujlabs.thumbolt.pairtest"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "1" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    // The same boxes to type in as the keyboard's own tests use.
    sourceSets["main"].apply { manifest.srcFile("AndroidManifest.xml"); java.setSrcDirs(listOf("java", "../../app/src/androidTest/java")) }
}
