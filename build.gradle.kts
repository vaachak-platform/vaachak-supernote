import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import io.gitlab.arturbosch.detekt.extensions.DetektExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.detekt)
    alias(libs.plugins.sonarqube)
}

val appVersionName = libs.versions.app.versionName.get()
version = appVersionName
val robolectricAndroidAll = libs.robolectric.android.all

// detekt runs on every module's main and test sources. The baseline lists findings in code
// carried over from Leisure Vaachak (mostly the comic engine); new code must not add to it.
subprojects {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    extensions.configure<DetektExtension> {
        buildUponDefaultConfig = true
        allRules = false
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        baseline = rootProject.file("config/detekt/baseline.xml")
        source.setFrom("src/main/java", "src/main/kotlin", "src/test/java", "src/test/kotlin")
    }

    // Robolectric normally downloads its Android runtime from Maven Central while tests run,
    // which fails when CI runners are rate-limited. Resolve it through Gradle (cached, retried)
    // and run Robolectric offline against that copy.
    val robolectricRuntime = configurations.create("robolectricRuntime") { isTransitive = false }
    dependencies.add(robolectricRuntime.name, robolectricAndroidAll)
    val robolectricDir = layout.buildDirectory.dir("robolectric-runtime")
    val prepareRobolectric = tasks.register<Sync>("prepareRobolectricRuntime") {
        from(robolectricRuntime)
        into(robolectricDir)
    }
    // Robolectric loads app classes through its own class loader; without these JaCoCo records none of them.
    pluginManager.withPlugin("jacoco") {
        tasks.withType<Test>().configureEach {
            extensions.configure<JacocoTaskExtension> {
                isIncludeNoLocationClasses = true
                excludes = listOf("jdk.internal.*")
            }
        }
    }
    tasks.withType<Test>().configureEach {
        dependsOn(prepareRobolectric)
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", robolectricDir.get().asFile.absolutePath)
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

sonar {
    properties {
        property("sonar.projectKey", "vaachak-platform_vaachak-supernote")
        property("sonar.organization", "vaachak-platform")
        property("sonar.host.url", "https://sonarcloud.io")
        property("sonar.projectVersion", appVersionName)
        property(
            "sonar.exclusions",
            listOf(
                "**/build/**",
                "**/R.class",
                "**/R$*.class",
                "**/BuildConfig.*",
                "**/src/main/res/**/*.webp",
                "**/src/main/res/**/*.png"
            ).joinToString(",")
        )
        property("sonar.coverage.exclusions", "**/*ComposableSingletons*.*")
    }
}

// Match each Sonar module to its own existing reports, not both reports at root.
listOf("core", "leisure").forEach { module ->
    val moduleProject = project(":$module")
    moduleProject.extensions.configure<org.sonarqube.gradle.SonarExtension>("sonar") {
        properties {
            property("sonar.coverage.jacoco.xmlReportPaths", moduleProject.file("build/reports/coverage/test/debug/report.xml").absolutePath)
            property("sonar.androidLint.reportPaths", moduleProject.file("build/reports/lint-results-debug.xml").absolutePath)
        }
    }
}
