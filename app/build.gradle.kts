import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

fun File.readProperties() = Properties().also { props ->
    reader().use { props.load(it) }
}

// Keep the shared signing credentials outside the checkout.
val signingFile = rootProject.file("local.properties").takeIf { it.isFile }
    ?.readProperties()?.getProperty("bside.signingProperties")?.let { rootProject.file(it) }

android {
    namespace = "dev.bside.lizhi"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.bside.lizhi"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "1.3.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    val releaseSigning = signingFile?.let { config ->
        val keys = config.readProperties()
        signingConfigs.create("personalRelease") {
            storeFile = config.parentFile.resolve(keys.getProperty("storeFile"))
            storeType = keys.getProperty("storeType", "PKCS12")
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = releaseSigning
        }
        create("personal") {
            initWith(getByName("release"))
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
