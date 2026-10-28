import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "br.com.voxlibris"
    compileSdk = 36
    defaultConfig {
        applicationId = "br.com.voxlibris"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation("com.k2fsa.sherpa:sherpa-onnx:1.12.32@aar")
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    // Readium 3.1.2 uses Kotlin 2.1.21, compatible with this project's Kotlin 2.2.10.
    implementation("org.readium.kotlin-toolkit:readium-shared:3.1.2")
    implementation("org.readium.kotlin-toolkit:readium-streamer:3.1.2")
    implementation("org.readium.kotlin-toolkit:readium-navigator:3.1.2")
    // Patched namespace parser; verify Readium's DOM/locator integration when changing this.
    implementation("org.jsoup:jsoup:1.23.2")
    implementation("androidx.fragment:fragment-ktx:1.8.7")
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.room:room-runtime:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.10.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Verify the upstream release, including native libraries, before compiling or packaging it.
val sherpaRelease by configurations.creating
dependencies { sherpaRelease("com.k2fsa.sherpa:sherpa-onnx:1.12.32@aar") }
val verifySherpaRelease by tasks.registering {
    inputs.files(sherpaRelease)
    doLast {
        val digest = MessageDigest.getInstance("SHA-256")
        sherpaRelease.singleFile.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        check(digest.digest().joinToString("") { "%02x".format(it) } ==
            "43450d480eda70de929be82711851e8e91d82ea640f7d2296c1f6526fd792cad") {
            "Sherpa-ONNX release checksum mismatch"
        }
    }
}
tasks.named("preBuild") { dependsOn(verifySherpaRelease) }
