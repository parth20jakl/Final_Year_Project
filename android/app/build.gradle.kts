plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sitelog.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.sitelog.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("roborazzi.test.record", "true")
                it.maxHeapSize = "1536m"
            }
        }
    }
}

// configs/plate_codes.json is the single source of truth: it is copied into the app's assets at build time.
abstract class CopyPlateCodes : DefaultTask() {
    @get:InputFile
    abstract val source: RegularFileProperty

    @get:OutputDirectory
    abstract val out: DirectoryProperty

    @TaskAction
    fun run() {
        source.get().asFile.copyTo(out.get().file("plate_codes.json").asFile, overwrite = true)
    }
}

val copyPlateCodes = tasks.register<CopyPlateCodes>("copyPlateCodes") {
    source.set(rootProject.layout.projectDirectory.file("../configs/plate_codes.json"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyPlateCodes, CopyPlateCodes::out)
    }
}

dependencies {
    // 2026.09.00 (Compose 1.12) builds against SDK 37.0; newer releases need SDK 37.1.
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.19.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.80.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.80.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
