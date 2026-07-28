import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        load(FileInputStream(localPropertiesFile))
    }
}

fun localProp(key: String, default: String): String =
    (localProperties.getProperty(key) ?: System.getenv(key.uppercase().replace(".", "_"))) ?: default

android {
    namespace = "com.adri.costcogaswidget"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.adri.costcogaswidget"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        val apiId = localProp("telegram.api_id", "0")
        val apiHash = localProp("telegram.api_hash", "")
        val chatId = localProp("telegram.chat_id", "0")

        buildConfigField("int", "TELEGRAM_API_ID", apiId)
        buildConfigField("String", "TELEGRAM_API_HASH", "\"$apiHash\"")
        buildConfigField("long", "TELEGRAM_CHAT_ID", "${chatId}L")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // TDLib Java bindings. No official Maven artifact exists; this jar must be
    // compiled/downloaded manually and placed at app/libs/tdlib.jar.
    // See README.md for instructions. The corresponding native .so files go
    // under app/src/main/jniLibs/<abi>/libtdjni.so.
    implementation(files("libs/tdlib.jar"))
}
