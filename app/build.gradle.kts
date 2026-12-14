import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

// Single source of truth: version.properties (MAJOR.MINOR.PATCH, each part 0..99).
val versionParts: List<Int> = Properties()
    .apply { rootProject.file("version.properties").inputStream().use { load(it) } }
    .getProperty("VERSION_NAME")
    ?.split(".")
    ?.map { it.toInt() }
    ?: error("VERSION_NAME missing in version.properties")
require(versionParts.size == 3 && versionParts.all { it in 0..99 }) {
    "VERSION_NAME must be MAJOR.MINOR.PATCH with each part between 0 and 99"
}

android {
    namespace = "com.kmail.thekami"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.kmail.thekami"
        minSdk = 26
        targetSdk = 37
        versionCode = versionParts[0] * 10_000 + versionParts[1] * 100 + versionParts[2]
        versionName = versionParts.joinToString(".")
    }

    androidResources {
        localeFilters += listOf("en", "de", "ja", "bn", "hi", "ko")
    }

    // Signing values exist only in the release workflow (GitHub Secrets as env variables).
    signingConfigs {
        System.getenv("KMAIL_KEYSTORE_PATH")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("KMAIL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KMAIL_KEY_ALIAS")
                keyPassword = System.getenv("KMAIL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // CI's test APK can be installed alongside the production app without replacing its data.
            if (providers.gradleProperty("kmailPreview").isPresent) applicationIdSuffix = ".preview"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // The build uploaded to Google Play. Same as release, but src/play/AndroidManifest.xml takes out
        // the foreground service, so Play does not ask for a foreground service declaration and video.
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
        }
    }

    // Angus Mail ships duplicate license files.
    packaging {
        resources {
            pickFirsts += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.jsoup)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.work.runtime)

    implementation(libs.hilt.android)
    implementation(libs.room.runtime)
    implementation(libs.jakarta.mail.api)
    implementation(libs.angus.mail)
    implementation(libs.angus.activation)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.browser)
    implementation(libs.play.app.update)
    ksp(libs.hilt.compiler)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.orgjson)
}

room {
    schemaDirectory("$projectDir/schemas")
}
