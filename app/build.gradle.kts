plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.hareskhan.parkinsonvoicepoc"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.hareskhan.parkinsonvoicepoc"
        minSdk = 26
        targetSdk = 35
        versionCode = 21
        versionName = "0.21"
    }
    signingConfigs {
        getByName("debug") {
            val previewKey = System.getenv("PARKINSON_PREVIEW_KEYSTORE")
            if (!previewKey.isNullOrBlank()) storeFile = file(previewKey)
        }
        create("persistent") {
            val path = System.getenv("SIGNING_KEYSTORE_PATH")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            resValue("string", "app_name", "Parkinson’s Preview")
        }
        getByName("release") {
            resValue("string", "app_name", "Parkinson’s Tracker")
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("persistent")
        }
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}


dependencies {
    implementation("io.github.webrtc-sdk:android:150.7871.01")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.json:json:20240303")
}




