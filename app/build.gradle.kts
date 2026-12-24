plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.myapplication"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.riteshshete.mypal"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing comes from ~/.gradle/gradle.properties (MYPAL_KEYSTORE etc.), never from the repo; without it the release build is unsigned.
    val keystore = providers.gradleProperty("MYPAL_KEYSTORE").orNull
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = providers.gradleProperty("MYPAL_KEYSTORE_PASSWORD").get()
            keyAlias = providers.gradleProperty("MYPAL_KEY_ALIAS").get()
            keyPassword = providers.gradleProperty("MYPAL_KEY_PASSWORD").get()
        }
    }

    buildTypes {
        release {
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            // Off: shrinking only library packages crashed at start (IllegalAccessError between app and kotlin classes).
            // shortcut: unshrunk APK; turn R8 on for the whole app with keep rules (Room, LiteRT, Glance) once that is tested on a device
            optimization { enable = false }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    packaging { resources.excludes += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md") } // shipped by both android-mail and android-activation
    sourceSets["androidTest"].assets.directories.add("$projectDir/schemas") // exported Room schemas, read by MigrationTestHelper
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.icons.lucide)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.litertlm)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.jsoup)
    implementation(libs.android.mail) // Gmail over IMAP
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.greenmail) // in-memory IMAP server
    testImplementation(libs.org.json) // android.jar org.json is stubbed in JVM unit tests
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    constraints { debugImplementation(libs.kotlinx.serialization.core) } // room-testing needs 1.8+, but androidTest follows the debug app's older version
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}