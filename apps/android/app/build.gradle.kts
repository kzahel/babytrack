import org.gradle.api.tasks.Exec
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseVersion = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}

android {
    namespace = "org.babytrack.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.babytrack.app"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = providers.gradleProperty("releaseVersionCode").orElse(releaseVersion.getProperty("versionCode")).get().let {
            requireNotNull(it.toIntOrNull()?.takeIf { code -> code in 1..2100000000 }) {
                "releaseVersionCode must be an integer from 1 to 2100000000"
            }
        }
        versionName = providers.gradleProperty("releaseVersionName").orElse(releaseVersion.getProperty("versionName")).get().also {
            require(it.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+([.-][A-Za-z0-9.-]+)?"))) {
                "releaseVersionName must be a version such as 0.1.0 or 0.1.0-internal.1"
            }
        }
        // Match scripts/build_android_core.sh; dependency-only ABIs cannot run the app.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    testOptions { unitTests.isIncludeAndroidResources = true }

    sourceSets.getByName("main").apply {
        java.srcDir(layout.buildDirectory.dir("generated/rust/kotlin"))
        jniLibs.srcDir(layout.buildDirectory.dir("generated/rust/jniLibs"))
    }
    // Render the same fictional states against actual release BuildConfig values.
    // These sources belong only to unit tests, never to the release app.
    sourceSets.getByName("testRelease").java.srcDir("src/debug/java")
}

val buildRust by tasks.registering(Exec::class) {
    val repoRoot = rootProject.projectDir.resolve("../..").canonicalFile
    val generated = layout.buildDirectory.dir("generated/rust")
    inputs.files(fileTree(repoRoot.resolve("core")) { include("src/**", "Cargo.toml") })
    inputs.files(fileTree(repoRoot.resolve("core-ffi")) { include("src/**", "Cargo.toml") })
    inputs.files(fileTree(repoRoot.resolve("wire")) { include("src/**", "Cargo.toml") })
    inputs.file(repoRoot.resolve("Cargo.lock"))
    inputs.file(repoRoot.resolve("scripts/build_android_core.sh"))
    inputs.file(rootProject.projectDir.resolve("uniffi.toml"))
    outputs.dir(generated)
    commandLine("bash", repoRoot.resolve("scripts/build_android_core.sh"), generated.get().asFile)
}

tasks.named("preBuild") { dependsOn(buildRust) }

// Match API 26 and 35 in Robolectric's DefaultSdkProvider. Resolve each SDK
// separately because Gradle otherwise selects one version of the same module.
val robolectricSdkJars = listOf(
    "8.0.0_r4-robolectric-r1-i7",
    "15-robolectric-13954326-i7",
).map { version ->
    configurations.detachedConfiguration(
        dependencies.create("org.robolectric:android-all-instrumented:$version"),
    ).apply { isTransitive = false }
}
val robolectricSdkDirectory = layout.buildDirectory.dir("robolectric-sdk-jars")
val stageRobolectricSdkJars by tasks.registering(Sync::class) {
    from(robolectricSdkJars)
    into(robolectricSdkDirectory)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    // Apache-2.0 AndroidX icon set; activity icons per the interface design topic.
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("net.java.dev.jna:jna:5.19.1@aar")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.39.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.39.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}

// Normal unit tests skip image generation; the gallery task records real Compose
// screens in Robolectric Native Graphics, without launching the production Activity.
val recordScreenGallery by tasks.registering {
    group = "verification"
    description = "Render synthetic Android screens for the scrolling gallery"
    dependsOn("testDebugUnitTest")
}
tasks.withType<Test>().configureEach {
    // Gradle resolves the SDKs before the test JVM starts, including for the gallery.
    dependsOn(stageRobolectricSdkJars)
    inputs.files(stageRobolectricSdkJars).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("robolectric.dependency.dir", robolectricSdkDirectory.get().asFile.absolutePath)
    val recording = gradle.startParameter.taskNames.any { it.endsWith("recordScreenGallery") }
    systemProperty("babytrack.gallery.case", providers.gradleProperty("galleryCase").orElse("").get())
    val galleryViewport = providers.gradleProperty("galleryViewport").orElse("phone").get()
    require(galleryViewport in listOf("phone", "compact")) { "Use galleryViewport=phone or galleryViewport=compact" }
    val galleryDirectory = if (galleryViewport == "phone") "screen-gallery" else "screen-gallery-compact"
    systemProperty("babytrack.gallery.viewport", galleryViewport)
    systemProperty("babytrack.gallery.record", recording.toString())
    systemProperty("roborazzi.test.record", recording.toString())
    systemProperty("babytrack.gallery.output", layout.buildDirectory.dir("outputs/$galleryDirectory").get().asFile.absolutePath)
    if (recording) {
        filter { includeTestsMatching("org.babytrack.app.ScreenGalleryTest") }
        outputs.upToDateWhen { false }
    }
}
