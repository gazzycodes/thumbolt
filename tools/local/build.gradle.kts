// Checks the app without an Android SDK: compiles the sources against Robolectric's Android jar and
// runs the tests with real Skia drawing. GitHub builds the real app; this never makes an APK.
plugins { kotlin("jvm") version "2.1.0" }
val robo = File(System.getenv("ROBO_DIR") ?: (System.getProperty("user.home") + "/.robo"))
dependencies {
    compileOnly(files(robo.resolve("android-all-15-robolectric-12650502.jar")))
    testImplementation(files(robo.resolve("android-all-15-robolectric-12650502.jar")))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1") { exclude(group = "androidx.test"); exclude(group = "androidx.test.espresso"); exclude(group = "androidx.test.ext"); exclude(group = "androidx.annotation") }
}
kotlin { jvmToolchain(21); compilerOptions { suppressWarnings.set(true) } }
sourceSets {
    main { kotlin.srcDirs("../../app/src/main/kotlin"); resources.srcDirs() }
    test { java.srcDirs("stubs", "../../app/src/androidTest/java"); kotlin.srcDirs("../../app/src/test/kotlin", "../../app/src/androidTest/kotlin"); resources.srcDirs("../../app/src/main/assets", "../../app/src/test/resources") }
}
tasks.register("resolveAll") { doLast { listOf("testRuntimeClasspath", "testCompileClasspath", "kotlinCompilerClasspath", "kotlinBuildToolsApiClasspath", "kotlinCompilerPluginClasspathMain").forEach { n -> configurations.findByName(n)?.resolve() } } }
tasks.test {
    systemProperty("robolectric.offline", "true"); systemProperty("robolectric.usePreinstrumentedJars", "false")
    systemProperty("robolectric.dependency.dir", robo.path)
    systemProperty("shots", rootDir.resolve("build/shots").path)
    maxHeapSize = "4g"
    testLogging { showStandardStreams = true; events("failed", "passed") }
    outputs.upToDateWhen { false }
}
