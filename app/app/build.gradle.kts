plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "pe.vizka.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "pe.vizka.app"
        // 26 (Android 8) cubre practicamente todo el parque actual y nos da
        // las APIs de BLE y UsageStatsManager que necesitamos.
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1-ble"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    // Aporta collectAsStateWithLifecycle(), que usa la pantalla de pruebas.
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    debugImplementation("androidx.compose.ui:ui-tooling")

    // El motor de estado es logica pura de Kotlin: se prueba en la JVM, sin
    // emulador ni dispositivo. Ejecutar con: gradlew test
    testImplementation("junit:junit:4.13.2")
}
