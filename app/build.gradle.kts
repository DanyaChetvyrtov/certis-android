import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val apiOrigin = URI("https://certis.digital-hustle.ru")
require(apiOrigin.scheme == "https" && apiOrigin.host != null && apiOrigin.userInfo == null &&
    apiOrigin.path in listOf("", "/") && apiOrigin.query == null && apiOrigin.fragment == null
) { "certisApiOrigin must be an HTTPS origin" }

val debugApiOrigin = URI(providers.gradleProperty("certisDebugApiOrigin")
    .getOrElse(apiOrigin.toASCIIString()))
require(debugApiOrigin.scheme in listOf("http", "https") && debugApiOrigin.host != null &&
    debugApiOrigin.userInfo == null && debugApiOrigin.path in listOf("", "/") &&
    debugApiOrigin.query == null && debugApiOrigin.fragment == null
) { "certisDebugApiOrigin must be an HTTP or HTTPS origin" }

android {
    namespace = "ru.digitalhustle.certis"
    compileSdk = 36

    defaultConfig {
        applicationId = "ru.digitalhustle.certis"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.0"
        buildConfigField("String", "CERTIS_API_ORIGIN", "\"${apiOrigin.toASCIIString()}\"")
        manifestPlaceholders["usesCleartextTraffic"] = "false"
    }

    buildTypes {
        debug {
            buildConfigField("String", "CERTIS_API_ORIGIN", "\"${debugApiOrigin.toASCIIString()}\"")
            manifestPlaceholders["usesCleartextTraffic"] = (debugApiOrigin.scheme == "http").toString()
        }
        release {
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    coreLibraryDesugaring(libs.android.desugar)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}
