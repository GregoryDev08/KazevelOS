import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val kazevelKeystorePath = System.getenv("KEYSTORE") ?: "../../keys/kazevel.keystore"
val kazevelKeystoreFile = File(projectDir, kazevelKeystorePath)

android {
    namespace = "com.kazevel.air"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.kazevel.air"
        minSdk = 24
        targetSdk = 34
        versionCode = 4
        versionName = "2.0.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
            buildConfigField("String", "EDITION", "\"full\"")
            buildConfigField("boolean", "HAS_NOTIF_LISTENER", "true")
            buildConfigField("boolean", "HAS_CALL_BRIDGE", "true")
        }
        create("safe") {
            dimension = "edition"
            buildConfigField("String", "EDITION", "\"safe\"")
            buildConfigField("boolean", "HAS_NOTIF_LISTENER", "false")
            buildConfigField("boolean", "HAS_CALL_BRIDGE", "false")
        }
    }

    signingConfigs {
        if (kazevelKeystoreFile.exists()) {
            create("kazevelRelease") {
                storeFile = kazevelKeystoreFile
                storePassword = System.getenv("KEYSTORE_PASS") ?: "kazevel2026"
                keyAlias = System.getenv("KEY_ALIAS") ?: "kazevel"
                keyPassword = System.getenv("KEYSTORE_PASS") ?: "kazevel2026"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfig = signingConfigs.findByName("kazevelRelease")
                ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
