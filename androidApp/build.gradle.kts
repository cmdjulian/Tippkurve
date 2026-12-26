import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        allWarningsAsErrors = true
    }
}
dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "io.github.cmdjulian.tippkurve"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "io.github.cmdjulian.tippkurve"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionName = providers.gradleProperty("appVersion").get()
        // 1.2.3 becomes 10203, because Android only installs a higher number as an update.
        versionCode = versionName!!.split('.').fold(0) { code, part -> code * 100 + part.toInt() }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    // Only the release workflow and the owner have the key. Without it, the release APK stays unsigned.
    val keyFile = providers.environmentVariable("ANDROID_KEY_FILE").orNull
    val keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull
    if (keyFile != null) {
        signingConfigs.create("release") {
            storeFile = file(keyFile)
            storePassword = keyPassword
            keyAlias = "tippkurve"
            this.keyPassword = keyPassword
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    lint {
        warningsAsErrors = true
        // A new version somewhere else must not break the build.
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable")
    }
    buildFeatures {
        compose = true
    }
}
