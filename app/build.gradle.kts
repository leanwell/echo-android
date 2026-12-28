import java.io.File
import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val echoAllAbis: Boolean = (project.findProperty("echoAllAbis") as? String)?.toBoolean() == true
val echoAbis: String = (project.findProperty("echoAbis") as? String)
    ?: if (echoAllAbis) "arm64-v8a,armeabi-v7a,x86_64" else "arm64-v8a"
val skipRustBuild: Boolean = (project.findProperty("skipRustBuild") as? String)?.toBoolean() == true
val requireReleaseSigning: Boolean = (project.findProperty("requireReleaseSigning") as? String)?.toBoolean() == true
val echoVersionCodeOverride: Int? = (project.findProperty("echoVersionCode") as? String)?.toIntOrNull()
val echoVersionNameOverride: String? = (project.findProperty("echoVersionName") as? String)?.takeIf { it.isNotBlank() }

val keystorePropsText: String? = providers
    .fileContents(rootProject.layout.projectDirectory.file("keystore.properties"))
    .asText
    .orNull
val keystoreProps = Properties().apply {
    if (!keystorePropsText.isNullOrBlank()) {
        load(StringReader(keystorePropsText))
    }
}

val releaseStorePath: String? = providers.environmentVariable("ECHO_KEYSTORE_PATH").orNull
    ?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
val releaseStorePassword: String? = providers.environmentVariable("ECHO_KEYSTORE_PASSWORD").orNull
    ?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
val releaseKeyAlias: String? = providers.environmentVariable("ECHO_KEY_ALIAS").orNull
    ?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
val releaseKeyPassword: String? = providers.environmentVariable("ECHO_KEY_PASSWORD").orNull
    ?.takeIf { it.isNotBlank() }
    ?: keystoreProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }

val releaseKeystoreFile = releaseStorePath?.let { rawPath ->
    val rawFile = File(rawPath)
    if (rawFile.isAbsolute) rawFile else rootProject.file(rawPath)
}
val hasReleaseSigning = releaseKeystoreFile != null &&
    releaseKeystoreFile.exists() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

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
        versionCode = echoVersionCodeOverride ?: 3
        versionName = echoVersionNameOverride ?: "0.2.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += echoAbis.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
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
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else if (requireReleaseSigning) {
                throw GradleException(
                    "Release signing credentials are missing. Provide keystore.properties or set " +
                        "ECHO_KEYSTORE_PATH, ECHO_KEYSTORE_PASSWORD, ECHO_KEY_ALIAS, and ECHO_KEY_PASSWORD.",
                )
            }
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