import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Ключ подписи не лежит в git: локально он в .tooling/signing, в CI — из секретов.
val signingProperties = Properties().apply {
    val local = rootProject.file("../.tooling/signing/keystore.properties")
    if (local.exists()) {
        local.inputStream().use { load(it) }
    }
}

val signingKeystore: File? = run {
    val fromEnv = System.getenv("HD_KEYSTORE")
    val path = when {
        !fromEnv.isNullOrBlank() -> fromEnv
        else -> signingProperties.getProperty("storeFile")
            ?.let { rootProject.file("../.tooling/signing/$it").absolutePath }
    }
    path?.let { file(it) }?.takeIf { it.exists() }
}

val signingStorePassword = System.getenv("HD_KEYSTORE_PASSWORD")
    ?: signingProperties.getProperty("storePassword")
val signingKeyAlias = System.getenv("HD_KEY_ALIAS")
    ?: signingProperties.getProperty("keyAlias")
val signingKeyPassword = System.getenv("HD_KEY_PASSWORD")
    ?: signingProperties.getProperty("keyPassword")

android {
    namespace = "dev.hardwaredisplay"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.hardwaredisplay"
        minSdk = 26
        targetSdk = 36
        versionCode = (project.findProperty("hdVersionCode") as String?)?.toIntOrNull() ?: 2
        versionName = (project.findProperty("hdVersionName") as String?) ?: "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signingKeystore != null && !signingStorePassword.isNullOrEmpty() && !signingKeyAlias.isNullOrEmpty()) {
            create("release") {
                storeFile = signingKeystore
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword ?: signingStorePassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Без ключа релиз падает на отладочную подпись, чтобы сборка не ломалась.
            signingConfig = if (signingConfigs.findByName("release") != null) {
                signingConfigs.getByName("release")
            } else {
                logger.warn("Ключ подписи не найден: release подписывается отладочным ключом.")
                signingConfigs.getByName("debug")
            }
        }
    }

    androidResources {
        // Приложение на русском; английский оставлен как запасной для системных строк.
        localeFilters += listOf("ru", "en")
    }

    splits {
        abi {
            isEnable = true
            reset()
            // arm64 и armeabi-v7a — телефоны, x86_64 — эмулятор для проверок.
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.mlkit.barcode)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
