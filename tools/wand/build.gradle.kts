plugins { id("com.android.application") }

android {
    namespace = "com.urujlabs.stand"
    compileSdk = 35
    defaultConfig { minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "1" }
    // The same little app under both names.
    flavorDimensions += "name"
    productFlavors { create("wand") { dimension = "name"; applicationId = "com.urujlabs.linkwand" }; create("kick") { dimension = "name"; applicationId = "com.uruj.sidekick" } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets["main"].apply { manifest.srcFile("AndroidManifest.xml"); java.setSrcDirs(listOf("java")) }
}
