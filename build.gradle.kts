plugins {
    id("com.android.application") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.1.20"
}

android {
    namespace = "dev.freedive"
    compileSdk = 35

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    flavorDimensions += "interaction"
    productFlavors {
        create("typed") { dimension = "interaction" }
        create("assistant") {
            dimension = "interaction"
            minSdk = 31
            applicationIdSuffix = ".assistant"
        }
    }

    sourceSets {
        getByName("test").java.srcDir("src/planner/kotlin")
        getByName("androidTest").java.srcDir("src/planner/kotlin")
    }

    buildFeatures { buildConfig = true }

    defaultConfig {
        applicationId = "dev.freedive"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 1
        versionName = "0.1.0-dev"
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
}
