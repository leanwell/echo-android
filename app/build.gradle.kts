plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val echoAllAbis: Boolean = (project.findProperty("echoAllAbis") as? String)?.toBoolean() == true
val echoAbis: String = (project.findProperty("echoAbis") as? String)
    ?: if (echoAllAbis) "arm64-v8a,armeabi-v7a,x86_64" else "arm64-v8a"
val skipRustBuild: Boolean = (project.findProperty("skipRustBuild") as? String)?.toBoolean() == true

android {
    namespace = "com.leanwell.echo"
    compileSdk {
        version = release(37)
    }
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "com.leanwell.echo"
        minSdk = 33
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += echoAbis.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
    sourceSets {
        getByName("main") {
            kotlin.directories.add("build/generated/uniffi/main/kotlin")
        }
    }
}

val rootDirPath = rootProject.projectDir.absolutePath
val appDirPath = projectDir.absolutePath
val skipBuildFlag = skipRustBuild
val isReleaseRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true)
}

val buildRustCore = tasks.register<Exec>("buildRustCore") {
    group = "rust"
    description = "Compile rust/echo-core with Android NDK and generate UniFFI Kotlin bindings"

    val profile = if (isReleaseRequested) "release" else "debug"
    workingDir = file(rootDirPath)
    commandLine(
        "python",
        "$rootDirPath/scripts/build_rust_android.py",
        "--profile",
        profile,
        "--abis",
        echoAbis,
    )
    inputs.dir("$rootDirPath/rust/echo-core/src")
    inputs.file("$rootDirPath/rust/echo-core/Cargo.toml")
    outputs.dir("$appDirPath/src/main/jniLibs")
    outputs.dir(layout.buildDirectory.dir("generated/uniffi/main/kotlin"))
}

if (!skipBuildFlag) {
    tasks.named("preBuild").configure {
        dependsOn(buildRustCore)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.common)
    implementation(libs.onnxruntime.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.liquid)
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}