plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.kingston.jarvis"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.kingston.jarvis"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.0.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "BUILD_NUMBER", "\"${System.getenv("GITHUB_RUN_NUMBER") ?: "local"}\"")
        // Release CI can opt into arm64-only native packaging. Debug/emulator builds
        // remain multi-ABI so the x86_64 test emulator and local devices are supported.
        if (providers.gradleProperty("jarvisCiArm64Only").orNull == "true") {
            ndk { abiFilters += "arm64-v8a" }
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // CI debug builds use one repository-secret-backed key so repeated APKs
    // remain update-compatible. Local builds retain Android's standard debug key.
    val ciDebugKeystorePath = System.getenv("JARVIS_DEBUG_KEYSTORE_PATH")
    val ciDebugKeystorePassword = System.getenv("JARVIS_DEBUG_KEYSTORE_PASSWORD")
    val ciDebugSigningConfig = if (!ciDebugKeystorePath.isNullOrBlank() && !ciDebugKeystorePassword.isNullOrBlank()) {
        signingConfigs.create("ciDebug") {
            storeFile = file(ciDebugKeystorePath)
            storePassword = ciDebugKeystorePassword
            keyAlias = "jarvis-debug"
            keyPassword = ciDebugKeystorePassword
            storeType = "JKS"
        }
    } else null

    // Installable staging identity: preserves the existing signed production app on-device.
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".staging"
            if (ciDebugSigningConfig != null) signingConfig = ciDebugSigningConfig
        }
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
        jniLibs.pickFirsts += "**/libc++_shared.so"
    }
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/dailySearchAssets"))
    sourceSets.getByName("test").resources.srcDir("src/main/assets")
}
// Media3 1.5.x resolved Guava 33.3.1-android, affected by CVE-2026-102554.
// Keep all transitive Guava consumers on the fixed Android artifact.
configurations.configureEach {
    resolutionStrategy.force("com.google.guava:guava:33.7.2-android")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.1")
    implementation("androidx.work:work-runtime:2.10.2")
    implementation("androidx.media3:media3-common:1.11.1")
    implementation("androidx.media3:media3-transformer:1.11.1")
    implementation("androidx.media3:media3-effect:1.11.1")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.core:core-ktx:1.15.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
    testImplementation("org.mockito:mockito-core:5.14.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation(files("libs/sherpa-onnx-2.0.3.aar"))
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.1")
    androidTestImplementation("com.squareup.okhttp3:okhttp-tls:4.12.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

val copyDailySearchSources by tasks.registering(Copy::class) {
    from(rootProject.file("data_pipeline/daily_sources.json"))
    into(layout.buildDirectory.dir("generated/dailySearchAssets"))
}
tasks.named("preBuild").configure { dependsOn(copyDailySearchSources) }
