plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

val generatedJni = layout.buildDirectory.dir("generated/jniLibs")
val buildStudyNative by tasks.registering(Exec::class) {
    group = "build"
    description = "Build the Study Rust JNI library with the API 27 NDK compiler"
    workingDir(rootProject.projectDir)
    commandLine("bash", rootProject.file("tools/study-native-build.sh"), generatedJni.get().asFile.absolutePath)
    inputs.files(rootProject.fileTree("native") { exclude("target/**") }, rootProject.file("tools/study-native-build.sh"))
    outputs.dir(generatedJni)
    // Re-check SDK/toolchain and rebuild with Cargo's incremental graph, even after toolchain changes.
    outputs.upToDateWhen { false }
}

android {
    namespace = "org.vaachak.supernote.nativebridge"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    ndkVersion = "27.2.12479018"

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        ndk { abiFilters += "arm64-v8a" }
        consumerProguardFiles("consumer-rules.pro")
    }
    sourceSets["main"].jniLibs.srcDir(generatedJni)
    buildTypes { debug { enableUnitTestCoverage = true } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    lint {
        error += "NewApi"
        abortOnError = true
        xmlReport = true
        sarifReport = true
    }
}

tasks.matching { it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("JniLibFolders")) }
    .configureEach { dependsOn(buildStudyNative) }

dependencies { testImplementation(libs.junit) }
