// inkread — single-module Android project (RR1-FR2). The Rust core is built separately by
// buildApk.sh (cargo-ndk) and bundled from app/src/main/jniLibs/.
pluginManagement {
    // Use the newer D8 only for the isolated test variants (synthetic checksum fix).
    if (gradle.startParameter.projectProperties["studyDeviceQa"] == "true") {
        buildscript {
            repositories {
                google()
                mavenCentral()
            }
            dependencies {
                classpath("com.android.tools:r8:8.9.35")
            }
        }
    }

    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "inkread"
include(":app")
// RR19-FR4b pen-latency spike — a SEPARATE measurement APK (not the reader). Standalone
// module so it builds/installs independently of the M0 reader bring-up.
// Study: omit the upstream measurement APK.
