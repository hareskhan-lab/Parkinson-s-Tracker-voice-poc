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
        versionCode = 2
        versionName = "0.2"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies { implementation("androidx.webkit:webkit:1.12.1") }
