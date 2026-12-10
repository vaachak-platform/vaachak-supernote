plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

// Release signing is local only: values come from ~/.gradle/gradle.properties or the
// interactive release script, never from CI. See docs/RELEASE_SIGNING.md.
val isReleaseTaskRequested = gradle.startParameter.taskNames.any { task ->
    task.lowercase().let { "release" in it || "bundle" in it }
}
fun signingValue(name: String): String? =
    System.getenv("ORG_GRADLE_PROJECT_$name") ?: providers.gradleProperty(name).orNull

android {
    namespace = "org.vaachak.supernote.leisure"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.vaachak.supernote.leisure"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = libs.versions.app.versionCode.get().toInt()
        versionName = libs.versions.app.versionName.get()
    }

    val releaseSigning = if (isReleaseTaskRequested) {
        signingConfigs.create("release") {
            val keystore = file(signingValue("VAACHAK_KEYSTORE_FILE") ?: "vaachak-key.jks")
            if (!keystore.exists()) throw GradleException("Missing release keystore: ${keystore.absolutePath}")
            storeFile = keystore
            storeType = if (keystore.extension.lowercase() in setOf("p12", "pfx", "pkcs12")) "PKCS12" else "JKS"
            storePassword = signingValue("VAACHAK_KEYSTORE_PASSWORD") ?: throw GradleException("Missing VAACHAK_KEYSTORE_PASSWORD")
            keyAlias = signingValue("VAACHAK_KEY_ALIAS") ?: throw GradleException("Missing VAACHAK_KEY_ALIAS")
            keyPassword = signingValue("VAACHAK_KEY_PASSWORD") ?: throw GradleException("Missing VAACHAK_KEY_PASSWORD")
        }
    } else {
        null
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
            if (releaseSigning != null) signingConfig = releaseSigning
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
