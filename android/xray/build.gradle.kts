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
    // Genuine Xray-core Android Archive compiled by scripts/build-xray-aar.sh
    api(files("libs/libxraybridge.aar"))
    testImplementation(libs.junit)
}
