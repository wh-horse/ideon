import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.ideon"
    compileSdk = 35

    val appVersionCode = providers.gradleProperty("IDEON_VERSION_CODE").orNull?.toIntOrNull() ?: 2010
    val appVersionName = providers.gradleProperty("IDEON_VERSION_NAME").orNull?.takeIf { it.isNotBlank() } ?: "0.2.1"
    val defaultUpdateRepo = (providers.gradleProperty("IDEON_UPDATE_REPO").orNull ?: "").replace("\"", "").trim()

    val customKeystorePath = (providers.environmentVariable("IDEON_KEYSTORE_PATH").orNull
        ?: providers.gradleProperty("IDEON_KEYSTORE_PATH").orNull)
        ?.takeIf { it.isNotBlank() }

    signingConfigs {
        create("releaseCompat") {
            val ksFile = customKeystorePath?.let { file(it) }?.takeIf { it.exists() }
            if (ksFile != null) {
                storeFile = ksFile
                storePassword = providers.environmentVariable("IDEON_KEYSTORE_PASSWORD").orNull
                    ?.takeIf { it.isNotBlank() } ?: "android"
                keyAlias = providers.environmentVariable("IDEON_KEY_ALIAS").orNull
                    ?.takeIf { it.isNotBlank() } ?: "androiddebugkey"
                keyPassword = providers.environmentVariable("IDEON_KEY_PASSWORD").orNull
                    ?.takeIf { it.isNotBlank() } ?: "android"
            } else {
                val debugCfg = getByName("debug")
                storeFile = debugCfg.storeFile
                storePassword = debugCfg.storePassword
                keyAlias = debugCfg.keyAlias
                keyPassword = debugCfg.keyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "app.ideon"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "DEFAULT_UPDATE_REPO", "\"$defaultUpdateRepo\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("releaseCompat")
        }
        debug {
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/INDEX.LIST"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:format"))
    implementation(project(":core:storage"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlin.test.junit)
}
