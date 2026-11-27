plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "fr.swann.swannp3"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.swann.swannp3"
        minSdk = 29
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        create("swann") {
            // Clé fixe pour que chaque nouvel APK s'installe par-dessus l'ancien.
            // Si les secrets KEYSTORE_B64 / KEYSTORE_PASS existent, le workflow les utilise à la place.
            val custom = rootProject.file("keystore/release.jks")
            if (custom.exists() && !System.getenv("KEYSTORE_PASS").isNullOrEmpty()) {
                storeFile = custom
                storePassword = System.getenv("KEYSTORE_PASS")
                keyAlias = System.getenv("KEYSTORE_ALIAS") ?: "swannp3"
                keyPassword = System.getenv("KEYSTORE_PASS")
            } else {
                storeFile = rootProject.file("keystore/swannp3-debug.jks")
                storePassword = "swannp3debug"
                keyAlias = "swannp3"
                keyPassword = "swannp3debug"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("swann")
        }
        debug {
            signingConfig = signingConfigs.getByName("swann")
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
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val media3 = "1.5.1"
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
