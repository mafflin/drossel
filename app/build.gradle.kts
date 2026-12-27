plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** Each one needs memory for its own simulated Android. */
val MOST_TEST_PROCESSES = 4

android {
    namespace = "app.drossel"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "app.drossel"
        minSdk = 29
        // Targeting 37 would require the ACCESS_LOCAL_NETWORK permission to talk to the camera.
        targetSdk = 36
        versionCode = 11
        versionName = "$versionCode"
    }

    buildTypes {
        debug {
            // Can be installed next to the one from Google Play.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        disable += "OldTargetApi" // See targetSdk above.
        warningsAsErrors = true
        // New releases shouldn't break the build.
        informational +=
            listOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            test.useJUnitPlatform()
            // Many tests wait for real time to pass, so running them one by one is slow.
            val halfOfCores = Runtime.getRuntime().availableProcessors() / 2
            test.maxParallelForks = halfOfCores.coerceIn(1, MOST_TEST_PROCESSES)
        }
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors = true
    }
}

tasks.named("detekt") { dependsOn("detektDebug", "detektDebugUnitTest") }

dependencies {
    implementation(project(":camera"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.coroutines.android)
    implementation(libs.lifecycle.runtime.compose)

    testImplementation(testFixtures(project(":camera")))
    testImplementation(libs.kotlin.test)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.launcher)

    // Robolectric simulates Android, and needs JUnit 4.
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testRuntimeOnly(libs.junit.vintage)
}
