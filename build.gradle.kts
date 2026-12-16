plugins {
    id("com.android.application") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.1.20"
}

android {
    namespace = "dev.freedive"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.freedive"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-dev"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
