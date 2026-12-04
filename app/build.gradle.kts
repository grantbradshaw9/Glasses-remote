import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The signing key is restored from a GitHub secret during the build so every
// version is signed the same way and installs over the previous one.
val releaseKeystore = rootProject.file("release.keystore")
val keystorePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""

android {
    namespace = "com.glassesremote"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.glassesremote"
        minSdk = 31
        targetSdk = 35
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0.$versionCode"
    }

    signingConfigs {
        if (releaseKeystore.exists() && keystorePassword.isNotEmpty()) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = keystorePassword
                keyAlias = "glassesremote"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
