import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions { allWarningsAsErrors = true }
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.compose.ui)
    // Brings its own main dispatcher, so kotlinx-coroutines-swing must not be added.
    implementation(libs.nucleus.application)
    implementation(libs.nucleus.autolaunch)
    implementation(libs.nucleus.tray)
    // For the default architecture-specific Skia library.
    implementation(compose.desktop.currentOs)

    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "io.github.cmdjulian.tippkurve.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Tippkurve"
            packageVersion = providers.gradleProperty("appVersion").get()
            description = "Tippkurve"
            vendor = "cmdjulian"

            modules("java.instrument", "java.management", "java.prefs", "jdk.unsupported")

            macOS {
                // Must stay the same: macOS ties the autostart to this id and the place of the first app that used it.
                bundleID = "io.github.cmdjulian.tippkurve.desktop"
                iconFile = file("icons/icon.icns")
            }
            windows {
                iconFile = file("icons/icon.ico")
                menu = true
                shortcut = true
                // Installs without an administrator.
                perUserInstall = true
                // Must stay the same, or a new version would be installed next to the old one.
                upgradeUuid = "59387172-51f8-4529-b0dc-1883eba9ecf2"
            }
            linux {
                packageName = "tippkurve"
                debMaintainer = "cmdjulian@users.noreply.github.com"
                appCategory = "Sports"
                shortcut = true
                iconFile = file("icons/icon.png")
            }
        }
    }
}

// Without this, the Dock shows the Java icon when the app is started with hot reload from Android Studio.
if (System.getProperty("os.name").startsWith("Mac")) {
    tasks.withType<JavaExec>().configureEach {
        jvmArgs("-Xdock:name=Tippkurve", "-Xdock:icon=${layout.projectDirectory.file("icons/icon.icns").asFile}")
    }
}
