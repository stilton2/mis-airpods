import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "es.kalvo.airpods"
    // material3 1.5 (Expressive) needs compileSdk 37; targetSdk stays 36 as in the other apps.
    compileSdk = 37

    defaultConfig {
        applicationId = "es.kalvo.airpods"
        minSdk = 30
        targetSdk = 36
        versionCode = 5
        versionName = "1.3.1"
    }

    // Release signing: only if `firma.properties` exists in the project root (never committed). Same scheme as escaner-qr.
    val firma = rootProject.file("firma.properties")
    if (firma.exists()) {
        val p = Properties().apply { firma.inputStream().use { load(it) } }
        signingConfigs {
            create("propia") {
                storeFile = file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (firma.exists()) signingConfig = signingConfigs.getByName("propia")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        optIn.addAll("androidx.compose.material3.ExperimentalMaterial3Api", "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
    }
}

dependencies {
    // Jetpack Compose + Material 3 Expressive (Google, Apache 2.0).
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3:1.5.0-beta02")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    // Reconocimiento de actividad (Transition API) y ubicacion: Google Play services (libreria de Google, licencia de Android SDK).
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Mapa dentro de la app sin clave: OpenStreetMap con osmdroid (Apache 2.0, Maven Central).
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    testImplementation("junit:junit:4.13.2")
}
