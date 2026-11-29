import java.security.MessageDigest
import java.security.KeyStore
import java.security.PrivateKey
import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
val releaseCode = providers.gradleProperty("voxVersionCode").orNull
val releaseName = providers.gradleProperty("voxVersionName").orNull
val signingEnvironment = listOf("VOXLIBRIS_KEYSTORE", "VOXLIBRIS_STORE_PASSWORD", "VOXLIBRIS_KEY_ALIAS",
    "VOXLIBRIS_KEY_PASSWORD", "VOXLIBRIS_CERT_SHA256").associateWith { providers.environmentVariable(it).orNull }
check(signingEnvironment.values.all { it.isNullOrBlank() } || !gradle.startParameter.isConfigurationCacheRequested) {
    "Signing credentials must not be persisted in the Gradle configuration cache. Use --no-configuration-cache."
}
val hasReleaseSigning = signingEnvironment.values.all { !it.isNullOrBlank() }
android {
    namespace = "br.com.voxlibris"
    compileSdk = 36
    defaultConfig {
        applicationId = "br.com.voxlibris"
        minSdk = 26
        targetSdk = 36
        versionCode = releaseCode?.toIntOrNull()?.takeIf { it in 1..2100000000 } ?: 1
        versionName = releaseName ?: "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (hasReleaseSigning) create("distribution") {
            storeFile = file(signingEnvironment.getValue("VOXLIBRIS_KEYSTORE")!!)
            storePassword = signingEnvironment.getValue("VOXLIBRIS_STORE_PASSWORD")
            keyAlias = signingEnvironment.getValue("VOXLIBRIS_KEY_ALIAS")
            keyPassword = signingEnvironment.getValue("VOXLIBRIS_KEY_PASSWORD")
        }
    }
    buildTypes.getByName("release") {
        isDebuggable = false
        if (hasReleaseSigning) signingConfig = signingConfigs.getByName("distribution")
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
val validateReleaseIdentity by tasks.registering {
    doLast {
        check(hasReleaseSigning) { "Release signing requires all VOXLIBRIS_ signing environment variables. See RELEASE.md." }
        check(releaseCode?.toIntOrNull() in 1..2100000000 &&
            releaseName?.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][0-9A-Za-z.-]+)?")) == true) {
            "Release requires explicit valid -PvoxVersionCode and -PvoxVersionName."
        }
        val keystore = file(signingEnvironment.getValue("VOXLIBRIS_KEYSTORE")!!)
        check(File(signingEnvironment.getValue("VOXLIBRIS_KEYSTORE")!!).isAbsolute && keystore.isFile &&
            !keystore.canonicalFile.toPath().startsWith(rootDir.parentFile.canonicalFile.toPath())) {
            "Release keystore must be an existing file outside the repository."
        }
        val expected = signingEnvironment.getValue("VOXLIBRIS_CERT_SHA256")!!.replace(":", "").lowercase()
        check(expected.matches(Regex("[0-9a-f]{64}"))) { "Release requires a trusted SHA-256 certificate fingerprint." }
        val verified = try {
            val store = KeyStore.getInstance(keystore, signingEnvironment.getValue("VOXLIBRIS_STORE_PASSWORD")!!.toCharArray())
            val alias = signingEnvironment.getValue("VOXLIBRIS_KEY_ALIAS")!!
            val key = store.getKey(alias, signingEnvironment.getValue("VOXLIBRIS_KEY_PASSWORD")!!.toCharArray())
            val certificate = store.getCertificate(alias)
            key is PrivateKey && certificate != null &&
                MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) } == expected
        } catch (_: Exception) { false }
        check(verified) { "Release signing identity could not be verified. Check the protected keystore, credentials and trusted fingerprint." }
    }
}
tasks.configureEach { if (name == "preReleaseBuild") dependsOn(validateReleaseIdentity) }
tasks.register("writeReleaseDependencyInventory") {
    val output = layout.buildDirectory.file("reports/release/runtime-dependencies.json")
    outputs.file(output)
    outputs.upToDateWhen { false }
    doLast {
        val dependencies = configurations.getByName("releaseRuntimeClasspath").incoming.resolutionResult.allComponents
            .filter { it.id is org.gradle.api.artifacts.component.ModuleComponentIdentifier }
            .mapNotNull { it.moduleVersion }
            .map { mapOf("package" to mapOf("ecosystem" to "Maven", "name" to "${it.group}:${it.name}"), "version" to it.version) }
            .distinct().sortedBy { it["package"].toString() }
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(dependencies)))
        }
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    constraints {
        implementation("com.google.guava:guava:33.7.2-android") {
            because("GHSA-xxph-c9ww-hj94 affects the transitive 33.3.1-android version")
        }
    }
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
    testImplementation("org.json:json:20240303")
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
