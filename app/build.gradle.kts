// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val ciVersionCode = (project.findProperty("versionCode") as? String)?.toIntOrNull() ?: 1
val builtOnDay = runCatching {
    providers.exec { commandLine("git", "log", "-1", "--format=%ct") }.standardOutput.asText.get().trim().toLong()
}.getOrElse { System.currentTimeMillis() / 1_000L } / 86_400L
val ciVersionName = (project.findProperty("versionName") as? String) ?: "0.1.0"

android {
    namespace = "xyz.liecosys.papertabs"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "xyz.liecosys.papertabs"
        minSdk = 33
        targetSdk = 36
        versionCode = ciVersionCode
        versionName = ciVersionName
        resValue("integer", "built_on_day", "0")

        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
        }
    }

    sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.setForkEvery(1L)
            it.maxParallelForks = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        }
    }

    buildTypes {
        release {
            resValue("integer", "built_on_day", "$builtOnDay")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        resValues = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

val testImages = listOf("13-robolectric-9030017-i7", "16-robolectric-13921718-i7").map { version ->
    configurations.detachedConfiguration(dependencies.create("org.robolectric:android-all-instrumented:$version"))
        .apply { isTransitive = false }
}
val testImageFolder = layout.buildDirectory.dir("test-images")
val fetchTestImages = tasks.register<Sync>("fetchTestImages") {
    from(testImages)
    into(testImageFolder)
}
tasks.withType<Test>().configureEach {
    dependsOn(fetchTestImages)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", testImageFolder.get().asFile.path)
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.glance.appwidget)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.bouncycastle.prov)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.room.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
