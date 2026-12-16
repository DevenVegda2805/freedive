buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // D8 must read LiteRT-LM's Kotlin 2.4 metadata.
        classpath("com.android.tools:r8:9.1.57")
    }
}

plugins {
    id("com.android.library") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.4.0"
}

val sharedPlannerDir = layout.buildDirectory.dir("generated/planner")
val sharedPlanner by tasks.registering(Sync::class) {
    from("../../src/main/kotlin") {
        include(
            "dev/freedive/AppRequest.kt",
            "dev/freedive/ChineseRequests.kt",
            "dev/freedive/Commands.kt",
            "dev/freedive/EnglishRequests.kt",
            "dev/freedive/MultilingualRequests.kt",
            "dev/freedive/Suggestions.kt"
        )
        into("kotlin")
    }
    from("../../src/planner/kotlin") { into("kotlin") }
    from("../../src/test/resources") {
        include("suggestions-dev.tsv", "suggestions-heldout.tsv")
        into("assets")
    }
    into(sharedPlannerDir)
}

android {
    namespace = "dev.freedive.litert"
    compileSdk = 35
    testOptions.targetSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets.getByName("main").kotlin.srcDir(sharedPlannerDir.map { it.dir("kotlin") })
    sourceSets.getByName("androidTest").assets.srcDir(sharedPlannerDir.map { it.dir("assets") })
}

tasks.named("preBuild") {
    dependsOn(sharedPlanner)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
