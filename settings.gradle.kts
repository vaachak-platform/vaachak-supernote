pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Google's official mirror of Maven Central, tried first: Central often answers CI runners with 429.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's official mirror of Maven Central, tried first: Central often answers CI runners with 429.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "vaachak-supernote"
include(":core")
include(":leisure")

// Study V2 is an isolated development library until the application integration milestone.
if (providers.gradleProperty("studyV2").orNull == "true") {
    include(":study-native")
}
