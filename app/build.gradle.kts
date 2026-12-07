plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.example.flashlight"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.example.flashlight.absolute.patched"
        minSdk = 24
        targetSdk = 36
        versionCode = 30
        versionName = "2.0-patched"
    }
    androidResources {
        localeFilters.addAll(listOf("en", "ru"))
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions { jvmTarget = "1.8" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    bundle { language { enableSplit = false } }
    packaging {
        // The app has no kotlin-reflect dependency. Keep executable Kotlin code and omit its tooling data.
        resources.excludes += listOf("**/*.kotlin_builtins", "kotlin-tooling-metadata.json")
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
