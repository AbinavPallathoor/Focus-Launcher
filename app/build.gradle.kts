plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.focuslauncher.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.focuslauncher.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            // R8 strips and optimizes Compose substantially — a release launcher starts and
            // renders noticeably faster than an unshrunk one.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Personal sideloaded launcher — signing with the debug key keeps the fast release
            // build directly installable without a separate keystore.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    lint {
        // The release-time lint pass crashes on some local JDK setups and blocks
        // `assembleRelease` entirely; run `gradle lint` explicitly when wanted.
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")

    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // Installs Compose's bundled baseline profile so ART compiles the hot UI paths ahead of time
    // (without it a sideloaded build runs interpreted/JIT and animations stutter on older phones).
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
}
