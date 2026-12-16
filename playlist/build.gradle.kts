plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.freedive.playlist"
    compileSdk = 35

    bundle {
        language { enableSplit = false }
    }

    defaultConfig {
        applicationId = "dev.freedive.playlist"
        minSdk = 31
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = providers.gradleProperty("freediveVersionCode").get().toInt()
        versionName = providers.gradleProperty("freediveVersionName").get()
    }

    buildTypes {
        release {
            // Keep source archives and Git checkouts reproducible.
            vcsInfo.include = false
        }
        debug {
            versionNameSuffix = "-dev"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
