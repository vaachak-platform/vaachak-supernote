import java.security.MessageDigest
import groovy.json.JsonOutput

// inkread Android app module (RR1-FR2). minSdk 24 (NeoReader floor); arm64 only (RK3566).
// The Rust core (libreader.so) is produced by buildApk.sh via cargo-ndk into
// src/main/jniLibs/ BEFORE this assembles — Gradle just packages it.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlinx.kover")
}

android {
    namespace = "dev.jraghavan.inkread"
    compileSdk = 34

    defaultConfig {
        applicationId = "org.vaachak.supernote.study.readerqa"
        minSdk = 27
        targetSdk = 34
        // Version is injected by CI on a release build: release.yml passes the git tag via
        // ORG_GRADLE_PROJECT_inkread* env vars, which Gradle maps to these project properties.
        // Local/dev builds fall back to a clearly-marked -dev version with code 1.
        versionCode = (project.findProperty("inkreadVersionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("inkreadVersionName") as String?) ?: "1.0.0-dev"
        ndk {
            // RK3566 is arm64; M0 ships arm64 only (RR29-FR1).
            abiFilters += "arm64-v8a"
        }
    }

    // libreader.so + libpdfium.so are staged into src/main/jniLibs/ by buildApk.sh.
    sourceSets["main"].jniLibs.srcDirs("src/main/jniLibs")

    // Release signing (RR29-FR2 / ADR-INKREAD-0014 Decision 0). The keystore is supplied by CI via
    // env vars (release.yml decodes a repo secret to a file); local/dev builds leave them unset and
    // fall back to the debug key for sideload bring-up. A STABLE release key is the prerequisite for
    // the in-app self-updater: Android rejects an update whose signer differs from the installed app.
    val keystorePath = System.getenv("INKREAD_KEYSTORE_FILE")
        ?: project.findProperty("inkreadKeystoreFile") as String?
    signingConfigs {
        create("release") {
            if (!keystorePath.isNullOrBlank()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("INKREAD_KEYSTORE_PASSWORD")
                    ?: project.findProperty("inkreadKeystorePassword") as String?
                keyAlias = System.getenv("INKREAD_KEY_ALIAS")
                    ?: project.findProperty("inkreadKeyAlias") as String?
                keyPassword = System.getenv("INKREAD_KEY_PASSWORD")
                    ?: project.findProperty("inkreadKeyPassword") as String?
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Production-sign when a keystore is configured (CI); otherwise self-sign with the debug
            // key for local sideload bring-up. The self-updater stays inert (signer-pin fails closed)
            // until a release-key build is the installed one.
            signingConfig = if (!keystorePath.isNullOrBlank()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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
            val resolution = configuration.incoming.resolutionResult
            check(resolution.allDependencies.none { it is org.gradle.api.artifacts.result.UnresolvedDependencyResult })
            val modules = resolution.allComponents.mapNotNull { component ->
                val id = component.id
                when (id) {
                    is org.gradle.api.artifacts.component.ModuleComponentIdentifier -> mapOf("name" to "${id.group}:${id.module}", "version" to id.version)
                    is org.gradle.api.artifacts.component.ProjectComponentIdentifier -> null
                    else -> error("Unsupported component identity: $id")
                }
            }.distinct().sortedWith(compareBy({ it.getValue("name") }, { it.getValue("version") }))
            check(modules.isNotEmpty())
            val artifacts = configuration.incoming.artifacts.artifacts.mapNotNull { artifact ->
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
