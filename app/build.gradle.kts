import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The release signing key is never stored in the repository. Put its details in
// keystore.properties next to settings.gradle.kts (see keystore.properties.example),
// or set the AUTOCLICKER_* environment variables. Without them, release builds are unsigned.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

fun signingValue(key: String, env: String): String? =
    keystoreProps.getProperty(key)?.takeIf { it.isNotBlank() } ?: System.getenv(env)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("storeFile", "AUTOCLICKER_KEYSTORE")?.let { rootProject.file(it) }
val hasReleaseKey = releaseStoreFile?.isFile == true

android {
    namespace = "app.autoclicker"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.autoclicker"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "1.0.0"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = signingValue("storePassword", "AUTOCLICKER_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "AUTOCLICKER_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "AUTOCLICKER_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    // Leave out Google's encrypted dependency report, which app stores flag as unreadable data.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// ./gradlew releaseApk builds the signed release and copies it to
// build/dist/AutoClicker-v<versionName>.apk, the file name used for GitHub Releases.
val apkName = "AutoClicker-v${android.defaultConfig.versionName}.apk"
tasks.register<Copy>("releaseApk") {
    description = "Builds the signed release APK as build/dist/$apkName."
    group = "build"
    dependsOn("assembleRelease")
    doFirst {
        if (!hasReleaseKey) {
            throw GradleException("No release signing key. Set up keystore.properties as described in the README.")
        }
    }
    from(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
    into(rootProject.layout.buildDirectory.dir("dist"))
    rename { apkName }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.savedstate:savedstate-ktx:1.3.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
