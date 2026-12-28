plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.overcuriousity.learnharness"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.overcuriousity.learnharness"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // The icon's menu has to name the package, and that differs between the two.
            resValue("string", "app_id", "io.github.overcuriousity.learnharness")
        }
        debug {
            applicationIdSuffix = ".debug"
            resValue("string", "app_id", "io.github.overcuriousity.learnharness.debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    lint {
        warningsAsErrors = true
        // Newer versions exist all the time; that must not break a build.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }

    packaging {
        resources.excludes += "META-INF/{LICENSE*,NOTICE*,AL2.0,LGPL2.1,versions/**}"
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.18.0")
    // webkit brings this along, but in a version without the full-screen and keyboard helpers.
    implementation("androidx.core:core-ktx:1.20.0")
    // webkit brings this along, but in a version without the full-screen and keyboard helpers.
    implementation("androidx.core:core-ktx:1.20.0")

    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-web:3.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.7.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
    androidTestImplementation("com.squareup.okhttp3:okhttp-tls:5.5.1")
}
