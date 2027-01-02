plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val signingPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
val signingFile = rootProject.file("app/keystore/srhd.p12")
val hasSigningKey = signingPassword != null && signingFile.exists()

android {
    namespace = "ru.bgo.decktracker"
    compileSdk = 37

    defaultConfig {
        applicationId = "ru.bgo.decktracker"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.2.0"
    }

    signingConfigs {
        if (hasSigningKey) {
            create("release") {
                storeFile = signingFile
                storePassword = signingPassword
                keyAlias = "srhd"
                keyPassword = signingPassword
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (hasSigningKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")

    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")

    implementation(composeBom)

    // Android Compose
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")

    // Coil 3: загрузка изображений карт
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")

    // OCR скриншотов коллекции
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")

    // Debug tools
    debugImplementation("androidx.compose.ui:ui-tooling")
}
