import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

val istTz = TimeZone.getTimeZone("Asia/Kolkata")
val buildDateCode = (System.currentTimeMillis() / 1000L).toInt()
val buildDateName = SimpleDateFormat("yyyy.MM.dd-HHmm", Locale.US).apply { timeZone = istTz }.format(Date())

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

.toInt()
val buildDateName = SimpleDateFormat("yyyy.MM.dd-HHmm").apply { timeZone = istTz }.format(Date())

android {
    namespace = "com.example.app404"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.app404"
        minSdk = 26
        targetSdk = 35
        versionCode = buildDateCode
        versionName = buildDateName
    }

    signingConfigs {
        create("fixedDebug") {
            storeFile = file("release-key.jks")
            storePassword = "app404pass"
            keyAlias = "app404key"
            keyPassword = "app404pass"
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("fixedDebug")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.room:room-runtime:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}