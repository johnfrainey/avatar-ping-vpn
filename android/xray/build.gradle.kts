plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.avatarping.xray"
    compileSdk = providers.gradleProperty("avatarping.compileSdk").get().toInt()

    defaultConfig {
        minSdk = providers.gradleProperty("avatarping.minSdk").get().toInt()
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
    api(project(":core"))
    api(project(":config"))
    // The app packages the AAR directly; this JAR is only for compiling the adapter.
    compileOnly(files("libs/libxraybridge.jar"))
    testImplementation(libs.junit)
}
