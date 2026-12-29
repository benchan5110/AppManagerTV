import java.util.Properties

plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.1.0"
}

// 版本號只有一個來源：version.properties
val ver = Properties().apply {
    file("version.properties").inputStream().use { load(it) }
}

android {
    namespace = "com.doubao.tvappmanager"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.doubao.tvappmanager"
        minSdk = 21
        targetSdk = 34
        versionCode = ver.getProperty("versionCode").trim().toInt()
        versionName = ver.getProperty("versionName").trim()
    }

    // v9.9.7：示範 flavor 已移除 —— 新 UI 就是唯一介面，只出一套正式包。

    // 沿用原有目錄結構（src/ res/ AndroidManifest.xml 都在 repo 根），不必搬檔
    sourceSets {
        getByName("main") {
            manifest.srcFile("AndroidManifest.xml")
            java.srcDirs("src")
            kotlin.srcDirs("src")
            res.srcDirs("res")
        }
    }

    signingConfigs {
        create("appmanager") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "appmanager"
            keyPassword = "android"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("appmanager")
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("appmanager")
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    // 產物命名跟舊腳本一致：应用管家TV_v<版本>.apk
    applicationVariants.all {
        outputs.all {
            val out = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            out.outputFileName = "应用管家TV_v${ver.getProperty("versionName").trim()}.apk"
        }
    }
}
