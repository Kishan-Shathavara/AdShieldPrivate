import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.detekt)
}

android {
    namespace = "com.kishan.adshield"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.kishan.adshield"
        minSdk = 29
        targetSdk = 36
        // CI passes GITHUB_RUN_NUMBER so every build has a higher versionCode and
        // installs cleanly over the previous one. Local builds fall back to 100.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0) + 100
        versionName = "3.4.0"

        // Read optional update token from CI env var or gitignored local.properties (never hardcode in source).
        val localProps = Properties().apply {
            val f = rootProject.file("local.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        val githubUpdateToken = (System.getenv("GITHUB_UPDATE_TOKEN")
            ?: System.getenv("UPDATE_TOKEN")
            ?: localProps.getProperty("UPDATE_TOKEN")
            ?: localProps.getProperty("GITHUB_UPDATE_TOKEN")
            ?: "").trim()
        val escapedToken = githubUpdateToken.replace("\\", "\\\\").replace("\"", "\\\"")
        buildConfigField("String", "GITHUB_UPDATE_TOKEN", "\"$escapedToken\"")

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // Passwords come from the environment (GitHub Secrets in CI) - never hardcode them.
    val releaseKeystore = rootProject.file("app/release.keystore")
    val ksPass: String? = System.getenv("KS_PASS")
    val keyPass: String? = System.getenv("KEY_PASS") ?: ksPass
    val canSignRelease = releaseKeystore.exists() && ksPass != null && keyPass != null

    signingConfigs {
        if (canSignRelease) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = ksPass
                keyAlias = "adshield_key"
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinks the APK (it was ~40 MB because of material-icons-extended).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (canSignRelease) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }
    packaging {
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/**/LICENSE*",
                "/META-INF/LICENSE*",
                "/META-INF/NOTICE*"
            )
        }
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    baseline = file("detekt-baseline.xml")
}

dependencies {
    implementation(project(":core:domain"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    // HTTP/2 + connection pooling for DoH and blocklist downloads
    implementation(libs.okhttp)
    // Optional silent privileged execution for Auto reset network (Android 11+ non-root)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    // Debug-only memory leak detection (zero impact on release APK)
    debugImplementation(libs.leakcanary.android)
}
