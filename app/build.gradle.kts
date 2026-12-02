import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

fun loadPropertiesFile(file: java.io.File): Properties = Properties().apply {
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val versionProps = loadPropertiesFile(rootProject.file("version.properties"))
val appVersionCode = (project.findProperty("LUMO_VERSION_CODE")?.toString()
    ?: versionProps.getProperty("VERSION_CODE")
    ?: "1").trim().toInt()
val appVersionName = (project.findProperty("LUMO_VERSION_NAME")?.toString()
    ?: versionProps.getProperty("VERSION_NAME")
    ?: "1.0.0").trim()
val releaseRepoSlug = (project.findProperty("LUMO_RELEASE_REPO")?.toString()
    ?: System.getenv("LUMO_RELEASE_REPO")
    ?: versionProps.getProperty("GITHUB_RELEASE_REPO")
    ?: "").trim()
val releaseCertSha256 = (project.findProperty("LUMO_RELEASE_CERT_SHA256")?.toString()
    ?: System.getenv("LUMO_RELEASE_CERT_SHA256")
    ?: versionProps.getProperty("RELEASE_CERT_SHA256")
    ?: "").trim().lowercase()
val buildCommitSha = (System.getenv("GITHUB_SHA")?.take(7)
    ?: project.findProperty("LUMO_COMMIT_SHA")?.toString()
    ?: "local").trim()

val localProps = loadPropertiesFile(rootProject.file("local.properties"))
val localTmdbKey = (localProps.getProperty("tmdb.api.key") ?: "").trim()

val keystoreProps = loadPropertiesFile(rootProject.file("keystore.properties"))
val releaseStoreFilePath = (System.getenv("LUMO_KEYSTORE_PATH")
    ?: keystoreProps.getProperty("storeFile")
    ?: "").trim()
val releaseStorePassword = (System.getenv("LUMO_KEYSTORE_PASSWORD")
    ?: keystoreProps.getProperty("storePassword")
    ?: "").trim()
val releaseKeyAlias = (System.getenv("LUMO_KEY_ALIAS")
    ?: keystoreProps.getProperty("keyAlias")
    ?: "").trim()
val releaseKeyPassword = (System.getenv("LUMO_KEY_PASSWORD")
    ?: keystoreProps.getProperty("keyPassword")
    ?: "").trim()
val hasReleaseSigning = releaseStoreFilePath.isNotEmpty() &&
    file(releaseStoreFilePath).exists() &&
    releaseStorePassword.isNotEmpty() &&
    releaseKeyAlias.isNotEmpty() &&
    releaseKeyPassword.isNotEmpty()

val enableAbiSplits = project.findProperty("splitApks")?.toString()?.toBoolean()
    ?: gradle.startParameter.taskNames.any {
        it.contains("release", ignoreCase = true) && !it.contains("unittest", ignoreCase = true)
    }

fun String.escapeBuildConfig(): String = this.replace("\\", "\\\\").replace("\"", "\\\"")

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
    arg("room.generateKotlin", "true")
}

android {
    namespace = "io.github.cinevault.player"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.cinevault.player"
        minSdk = 28
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        buildConfigField("String", "LOCAL_TMDB_API_KEY", "\"${localTmdbKey.escapeBuildConfig()}\"")
        buildConfigField("String", "GITHUB_RELEASE_REPO", "\"${releaseRepoSlug.escapeBuildConfig()}\"")
        buildConfigField("String", "RELEASE_CERT_SHA256", "\"${releaseCertSha256.escapeBuildConfig()}\"")
        buildConfigField("String", "BUILD_COMMIT_SHA", "\"${buildCommitSha.escapeBuildConfig()}\"")
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(releaseStoreFilePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    splits {
        abi {
            isEnable = enableAbiSplits
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
            excludes += "/META-INF/versions/*/OSGI-INF/MANIFEST.MF"
        }
        jniLibs {
            useLegacyPackaging = true
            pickFirsts += "**/libc++_shared.so"
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

tasks.configureEach {
    if (name == "assembleRelease" || name == "bundleRelease" || name == "packageRelease") {
        doFirst {
            if (!hasReleaseSigning) {
                throw GradleException(
                    "Release signing credentials are missing! " +
                        "Configure LUMO_KEYSTORE_PATH/LUMO_KEYSTORE_PASSWORD/LUMO_KEY_ALIAS/LUMO_KEY_PASSWORD " +
                        "or local gitignored keystore.properties before building a Release artifact."
                )
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window.size)
    implementation(libs.androidx.compose.material.icons.extended)

    // Dual Playback Engines: Media3 (ExoPlayer + Jellyfin FFmpeg + libass ASS) + libmpv
    implementation(libs.libmpv.android)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.exoplayer.dash)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)
    implementation(libs.jellyfin.media3.ffmpeg)
    implementation(libs.ass.media)

    // Local Persistence (Room)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Concurrency, Serialization, Networking, Images, SMB
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.smbj)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
