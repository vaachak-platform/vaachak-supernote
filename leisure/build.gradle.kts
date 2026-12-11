import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

// Release signing is local only, the same scheme as TenSeven: the key never lives in this repository and
// never in CI. Either a git-ignored keystore.properties at the repository root (storeFile, storePassword,
// keyAlias, keyPassword) or the environment variables VAACHAK_KEYSTORE, VAACHAK_KEYSTORE_PASSWORD,
// VAACHAK_KEY_ALIAS and VAACHAK_KEY_PASSWORD. With neither, the release build is left unsigned.
// tools/build-release.sh sets them for one run. See docs/RELEASE_SIGNING.md.
val keystoreProperties =
    Properties().apply {
        val file = rootProject.file("keystore.properties")
        if (file.isFile) file.inputStream().use { load(it) }
    }

fun signingValue(property: String, variable: String): String? =
    (keystoreProperties.getProperty(property) ?: System.getenv(variable))?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("storeFile", "VAACHAK_KEYSTORE")
val releaseStorePassword = signingValue("storePassword", "VAACHAK_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "VAACHAK_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "VAACHAK_KEY_PASSWORD") ?: releaseStorePassword
val releaseSigned = listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias).all { it != null }

// The SHA-256 of the release certificate registered for org.vaachak.supernote.leisure in the Android
// Developer Console. VAACHAK_CERT_SHA256 overrides it for one build.
val registeredCertificateSha256: String? =
    System.getenv("VAACHAK_CERT_SHA256")?.lowercase()?.replace(":", "")?.takeIf { it.isNotBlank() }
        ?: rootProject.file("tools/registered-cert.sha256").takeIf { it.isFile }
            ?.readLines()?.map { it.trim().lowercase().replace(":", "") }
            ?.firstOrNull { it.matches(Regex("[0-9a-f]{64}")) }

android {
    namespace = "org.vaachak.supernote.leisure"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.vaachak.supernote.leisure"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        // tools/build-release.sh passes the release version; plain builds use gradle/libs.versions.toml.
        versionCode = (providers.gradleProperty("vaachak.versionCode").orNull ?: libs.versions.app.versionCode.get()).toInt()
        versionName = providers.gradleProperty("vaachak.versionName").orNull ?: libs.versions.app.versionName.get()
    }

    signingConfigs {
        if (releaseSigned) {
            create("release") {
                val keystore = rootProject.file(releaseStoreFile!!)
                storeFile = keystore
                storeType = if (keystore.extension.lowercase() in setOf("p12", "pfx", "pkcs12")) "PKCS12" else "JKS"
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            enableUnitTestCoverage = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseSigned) signingConfig = signingConfigs.getByName("release")
        }
    }


    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Real Skia-backed Bitmap/BitmapFactory, so comic pages and covers decode in JVM tests.
        unitTests.all { test ->
            test.systemProperty("robolectric.graphicsMode", "NATIVE")
            // MockK loads its agent into the test JVM. Allow that in-process, so it does not depend on
            // spawning a helper JVM (which fails on some local JDK setups), and without the JDK 21+ warning.
            test.jvmArgs("-Djdk.attach.allowAttachSelf=true", "-XX:+EnableDynamicAgentLoading")
            // tools/supernote_screenshots.sh passes -Pvaachak.screenshots=<folder> for release pictures.
            providers.gradleProperty("vaachak.screenshots").orNull?.let { test.systemProperty("vaachak.screenshots.dir", it) }
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }

    lint {
        error += "NewApi"
        abortOnError = true
        xmlReport = true
        sarifReport = true
    }

    applicationVariants.all {
        val variant = name.lowercase()
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "VaachakSupernote-v${versionName}-$variant.apk".replace("-debug-debug", "-debug")
        }
    }
}

dependencies {
    implementation(project(":core"))
    coreLibraryDesugaring(libs.android.desugar)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.documentfile)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.foundation)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.readium.shared)
    implementation(libs.readium.streamer)
    implementation(libs.readium.navigator)

    // RAR4/RAR5 CBR decoding. Source-available under the UnRAR license (not OSI-approved).
    implementation(libs.junrar)

    // OPDS catalogs: HTTPS only, see catalog/CatalogClient.kt.
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.mockk)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}

// CI assembles unsigned builds. When a key is supplied, fail before packaging unless it is the registered one.
if (releaseSigned) {
    val verifyRegisteredReleaseKey by tasks.registering {
        group = "verification"
        description = "Verify the signing key matches the certificate registered in the Android Developer Console"
        doLast {
            val expected = checkNotNull(registeredCertificateSha256) {
                "No registered certificate: put its SHA-256 in tools/registered-cert.sha256 or set VAACHAK_CERT_SHA256"
            }
            val file = rootProject.file(releaseStoreFile!!)
            check(file.isFile) { "Signing keystore is missing: $file" }
            val keystore = KeyStore.getInstance(file, releaseStorePassword!!.toCharArray())
            val certificate = keystore.getCertificate(releaseKeyAlias!!) ?: error("Release key alias was not found: $releaseKeyAlias")
            val actual = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            check(actual == expected) { "Wrong release signing certificate: expected the registered SHA-256 $expected; got $actual" }
            println("Registered release certificate verified: $actual")
        }
    }
    tasks.matching { it.name in setOf("packageRelease", "signReleaseBundle") }.configureEach {
        dependsOn(verifyRegisteredReleaseKey)
    }
}
