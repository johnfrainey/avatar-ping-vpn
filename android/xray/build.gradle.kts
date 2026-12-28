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
    // The local AAR is packaged directly into the app; do not re-export it from this AAR module.
    compileOnly(files("libs/libxraybridge.aar"))
    testImplementation(libs.junit)
}
