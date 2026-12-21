plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Номер версии задаёт автосборка (-PversionCode=...), локально будет 1
val vc = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "app.stroyraschet"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.stroyraschet"
        minSdk = 26
        targetSdk = 34
        versionCode = vc
        versionName = "1.0.$vc"
    }

    // Один и тот же ключ для всех сборок, чтобы обновления ставились поверх старой версии
    signingConfigs {
        create("shared") {
            storeFile = file("shared.keystore")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "stroyraschet"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("shared") }
        release { isMinifyEnabled = false }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
