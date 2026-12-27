import java.security.MessageDigest
import groovy.json.JsonOutput

// Vaachak Study for Supernote. Production signing is external to Gradle.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlinx.kover")
}

// Explicit opt-in, isolated physical-device qualifier. Never changes the normal QA application ID.
val studyDeviceQa = providers.gradleProperty("studyDeviceQa").orNull == "true"
val studyVisualQa = providers.gradleProperty("studyVisualQa").orNull == "true"
require(!studyVisualQa || studyDeviceQa) { "Visual QA requires opt-in device QA" }
val studyQaRunId = providers.gradleProperty("studyQaRunId").orNull
require(!studyDeviceQa || (studyQaRunId?.let { Regex("run[0-9a-f]{12}").matches(it) } == true)) {
    "Device/visual QA requires a fresh validated studyQaRunId"
}
require(studyDeviceQa || studyQaRunId == null) { "QA run identity is forbidden for normal build" }

// API 27 executes the shell tests; API 34/37 jars supply compile-time resources
// selected by the pinned Robolectric release. None are app runtime dependencies.
val studyHostSdkVersions = listOf("8.1.0-robolectric-4611349-i7", "14-robolectric-10818077-i7", "17-robolectric-16653203-i7")
val studyHostSdks = studyHostSdkVersions.map { version ->
    configurations.detachedConfiguration(dependencies.create("org.robolectric:android-all-instrumented:$version")).apply {
        isTransitive = false
    }
}
val studyHostSdkDir = layout.buildDirectory.dir("r4-host-sdk")
val prepareStudyHostSdk = tasks.register<Sync>("prepareStudyHostSdk") {
    studyHostSdks.forEach { from(it) }
    into(studyHostSdkDir)
}

val d08Predecessor = providers.gradleProperty("studyD08Predecessor").orNull
require(d08Predecessor == null || (d08Predecessor == "true" && !studyDeviceQa)) {
    "The D08 predecessor is restricted to the private upgrade rehearsal"
}

android {
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.dependsOn(prepareStudyHostSdk)
                test.systemProperty("robolectric.offline", "true")
                test.systemProperty("robolectric.usePreinstrumentedJars", "true")
                test.systemProperty("robolectric.dependency.dir", studyHostSdkDir.get().asFile.absolutePath)
                test.maxParallelForks = 1
                test.maxHeapSize = "3g"
            }
        }
    }
    namespace = "dev.jraghavan.inkread"
    compileSdk = 34

    defaultConfig {
        applicationId = "org.vaachak.supernote.study"
        minSdk = 27
        targetSdk = 34
        manifestPlaceholders["studyAppLabel"] = "Vaachak Study"
        if (studyDeviceQa) testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = if (d08Predecessor == "true") 1 else 2
        versionName = if (d08Predecessor == "true") "1.0.0-rc1" else "1.0.0"
        ndk {
            // RK3566 is arm64; M0 ships arm64 only (RR29-FR1).
            abiFilters += "arm64-v8a"
        }
    }

    // libreader.so + libpdfium.so are staged into src/main/jniLibs/ by buildApk.sh.
    sourceSets["main"].jniLibs.srcDirs("src/main/jniLibs")
    if (studyDeviceQa) {
        sourceSets["androidTest"].java.srcDir("src/deviceQaTest/java")
        if (studyVisualQa) sourceSets["androidTest"].java.srcDir("src/visualQaTest/java")
        sourceSets["androidTest"].assets.srcDir(rootProject.file("reader-core/tests/fixtures"))
    }

    buildTypes {
        debug {
            versionNameSuffix = "-dev"
            manifestPlaceholders["studyAppLabel"] = if (studyVisualQa) "Vaachak Study R4.5 VISUAL TEST" else if (studyDeviceQa) "Vaachak Study R4.5 DEVICE TEST" else "Vaachak Study Reader V2 QA"
            applicationIdSuffix = if (studyDeviceQa) {
                val mode = if (studyVisualQa) "r45visualqa" else "r45deviceqa"
                ".readerqa.$mode." + requireNotNull(studyQaRunId)
            } else {
                ".readerqa"
            }
            if (studyDeviceQa) enableAndroidTestCoverage = true
        }
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfig = null
        }
    }

    lint { error += "NewApi" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    // Don't let Gradle strip/recompress the prebuilt .so (it is already stripped).
    packaging {
        jniLibs.keepDebugSymbols += "**/libpdfium.so"
        jniLibs.keepDebugSymbols += "**/libreader.so"
        jniLibs.useLegacyPackaging = false
    }
}

dependencies {
    // Pinned to the last versions that build against compileSdk 34 (AGP 8.5.2). Newer androidx.core
    // (1.16+) demands compileSdk 35+ and AGP 9.1+, which is a deliberate migration — see dependabot
    // ignores. Bump these together with compileSdk + AGP, not piecemeal.
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    // Background scheduler for the daily auto-compile (#66). 2.9.x is the last line that builds
    // against compileSdk 34 (2.10+ needs SDK 35) — bump with compileSdk + AGP, not piecemeal.
    // Offline Study: no background network scheduler.

    // Host JVM unit tests for pure logic (e.g. PalmFilter) — run via :app:testDebugUnitTest, no
    // emulator/device needed (an emulator can't simulate the Supernote EMR pen anyway).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    // Test-only dependency: resolved only for the opt-in physical test, not the shipped app.
    if (studyDeviceQa) {
        androidTestImplementation("androidx.test:runner:1.5.2")
        androidTestImplementation("junit:junit:4.13.2")
    }
}

// Kotlin host-test coverage (Kover). This module is a single-Activity `Context`/UI shell that is
// overwhelmingly not host-unit-testable, so the *whole-module* line coverage is near zero by
// nature — a global threshold here would be theatre. The real signal is **patch coverage** (is the
// host-testable logic in a change actually tested?), surfaced in CI via Codecov's `kotlin` flag
// (patch status, currently informational — see codecov.yml). This block just produces the reports;
// generated classes are excluded so the number reflects our code.
kover {
    reports {
        filters {
            excludes {
                // Android generated classes (Kover does not exclude these by default).
                classes("*.BuildConfig", "*.R", "*.R\$*")
            }
        }
    }
}

// Exact resolved Maven graph for offline Study QA/release and host tests, not declared versions.
tasks.register("studyDependencyInventory") {
    val destination = layout.buildDirectory.file("reports/study-dependencies.json")
    outputs.file(destination)
    outputs.upToDateWhen { false }
    doLast {
        val result = listOf("debugRuntimeClasspath", "releaseRuntimeClasspath", "debugUnitTestRuntimeClasspath").associateWith { name ->
            val configuration = configurations.getByName(name)
            val sources = listOf(configuration) + if (name == "debugUnitTestRuntimeClasspath") studyHostSdks else emptyList()
            val resolutions = sources.map { it.incoming.resolutionResult }
            check(resolutions.all { resolution -> resolution.allDependencies.none { it is org.gradle.api.artifacts.result.UnresolvedDependencyResult } })
            val modules = resolutions.flatMap { resolution ->
                // Gradle detached configurations have a synthetic root identifier, not a Maven
                // dependency. Exclude only the root identified by the public resolution API.
                val rootId = resolution.rootComponent.get().id
                check(rootId !is org.gradle.api.artifacts.component.ModuleComponentIdentifier) {
                    "Unexpected Maven module as resolution root: $rootId"
                }
                resolution.allComponents.filterNot { it.id == rootId }
            }.mapNotNull { component ->
                val id = component.id
                when (id) {
                    is org.gradle.api.artifacts.component.ModuleComponentIdentifier -> mapOf("name" to "${id.group}:${id.module}", "version" to id.version)
                    is org.gradle.api.artifacts.component.ProjectComponentIdentifier -> null
                    else -> error("Unsupported component identity: $id")
                }
            }.distinct().sortedWith(compareBy({ it.getValue("name") }, { it.getValue("version") }))
            check(modules.isNotEmpty())
            val artifacts = sources.flatMap { it.incoming.artifacts.artifacts }.mapNotNull { artifact ->
                val id = artifact.id.componentIdentifier
                when (id) {
                    is org.gradle.api.artifacts.component.ModuleComponentIdentifier -> {
                        val digest = MessageDigest.getInstance("SHA-256")
                        artifact.file.inputStream().use { input ->
                            val buffer = ByteArray(65536)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                digest.update(buffer, 0, count)
                            }
                        }
                        mapOf("name" to "${id.group}:${id.module}", "version" to id.version,
                            "file" to artifact.file.name, "sha256" to digest.digest().joinToString("") { "%02x".format(it) })
                    }
                    is org.gradle.api.artifacts.component.ProjectComponentIdentifier -> null
                    else -> error("Unsupported artifact identity: $id")
                }
            }.distinct().sortedWith(compareBy({ it.getValue("name") }, { it.getValue("version") }, { it.getValue("file") }))
            mapOf("modules" to modules, "artifacts" to artifacts)
        }
        val output = destination.get().asFile
        output.parentFile.mkdirs()
        output.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(result)) + "\n")
    }
}
