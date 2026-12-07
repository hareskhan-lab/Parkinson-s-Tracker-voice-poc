plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("io.gitlab.arturbosch.detekt")
}
android {
    namespace = "com.hareskhan.parkinsonvoicepoc"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.hareskhan.parkinsonvoicepoc"
        manifestPlaceholders["appAuthRedirectScheme"] = "com.hareskhan.parkinsonvoicepoc"
        val rushClientId = System.getenv("RUSH_EPIC_CLIENT_ID").orEmpty().trim()
        require(rushClientId.isEmpty() || Regex("[A-Za-z0-9-]{1,128}").matches(rushClientId)) { "Invalid Rush Epic client ID." }
        buildConfigField("String", "RUSH_CLIENT_ID", "\"$rushClientId\"")
        minSdk = 26
        targetSdk = 35
        versionCode = 28
        versionName = "0.28"
        manifestPlaceholders["migrationExported"] = "false"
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
            manifestPlaceholders["migrationExported"] = "true"
            manifestPlaceholders["appAuthRedirectScheme"] = "com.hareskhan.parkinsonvoicepoc.preview"
            versionNameSuffix = "-preview"
            resValue("string", "app_name", "Parkinson’s Preview")
        }
        getByName("release") {
            resValue("string", "app_name", "Parkinson’s Tracker")
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("persistent")
        }
    }
    buildFeatures { buildConfig = true }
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
    implementation("net.openid:appauth:0.11.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("org.json:json:20240303")
    detektPlugins("io.gitlab.arturbosch.detekt:detekt-formatting:1.23.7")
}

detekt {
    buildUponDefaultConfig = false
    allRules = false
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    source.setFrom("src/main/java", "src/test/java")
}

val verifyNoUnusedAssets by tasks.registering {
    val assetFiles = fileTree("src/main/assets")
    val mainSources = fileTree("src/main") {
        exclude("assets/**")
        include("**/*.kt", "**/*.java", "**/*.xml")
    }
    inputs.files(assetFiles, mainSources)
    doLast {
        val haystack = mainSources.files.joinToString("\n") { it.readText() }
        val unused = assetFiles.files.sorted().mapNotNull { asset ->
            val rel = asset.relativeTo(file("src/main/assets")).invariantSeparatorsPath
            if (haystack.contains(rel)) null
            else "src/main/assets/$rel: Unreferenced asset is packaged into the APK; delete it or reference it in src/main."
        }
        if (unused.isNotEmpty()) {
            throw GradleException("Unused Android assets found:\n" + unused.joinToString("\n"))
        }
    }
}

tasks.named("check") { dependsOn("detekt", verifyNoUnusedAssets) }
tasks.withType<Test>().configureEach { dependsOn("detekt", verifyNoUnusedAssets) }






