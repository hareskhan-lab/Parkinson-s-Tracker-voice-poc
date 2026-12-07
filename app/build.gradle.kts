plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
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
}

val verifyNoReflectionOrUncheckedSuppress by tasks.registering {
    val sourceFiles = fileTree("src") { include("**/*.kt") }
    inputs.files(sourceFiles)
    doLast {
        val rules = listOf(
            Regex("""@Suppress\s*\([^)]*"UNCHECKED_CAST"""") to
                "Remove @Suppress(\"UNCHECKED_CAST\") and expose a typed internal property/method instead.",
            Regex("""\bgetDeclared(?:Field|Method)\s*\(""") to
                "Remove reflection on private members and expose a typed internal property/method instead.",
            Regex("""\bisAccessible\s*=\s*true\b""") to
                "Remove reflective accessibility override (isAccessible = true) and expose a typed internal property/method instead."
        )
        val violations = mutableListOf<String>()
        sourceFiles.files.sorted().forEach { file ->
            val rel = file.relativeTo(projectDir).path
            file.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trimStart()
                if (trimmed.startsWith("//") || trimmed.startsWith("*")) return@forEachIndexed
                for ((pattern, fix) in rules) {
                    if (pattern.containsMatchIn(line)) {
                        violations.add("$rel:${idx + 1}: $fix")
                    }
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Forbidden unchecked-cast suppression or private-member reflection found:\n" +
                    violations.joinToString("\n")
            )
        }
    }
}

tasks.named("check") { dependsOn(verifyNoReflectionOrUncheckedSuppress) }
tasks.withType<Test>().configureEach { dependsOn(verifyNoReflectionOrUncheckedSuppress) }






