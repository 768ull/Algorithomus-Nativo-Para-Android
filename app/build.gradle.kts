plugins {
    id("com.android.application")
}

android {
    namespace = "br.com.algorithomus.app"
    compileSdk = 35

    defaultConfig {
        // Test package is intentionally separate from earlier Algorithomus APKs.
        applicationId = "br.com.algorithomus.nativo.test"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-test"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
            versionNameSuffix = ""
        }
        release {
            isMinifyEnabled = false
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

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }
}

dependencies {
    // WebView support is used only by WebAppActivity, never by the native launcher.
    implementation("androidx.webkit:webkit:1.18.0")
}
