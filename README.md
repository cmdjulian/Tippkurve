# Tippkurve

[![Build](https://github.com/cmdjulian/Tippkurve/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/cmdjulian/Tippkurve/actions/workflows/build.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=cmdjulian_Tippkurve&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=cmdjulian_Tippkurve)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=cmdjulian_Tippkurve&metric=coverage)](https://sonarcloud.io/component_measures?id=cmdjulian_Tippkurve&metric=coverage)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](./LICENSE)

An unofficial app for Kicktipp with many more statistics and charts, for Android, iOS, macOS, Windows and Linux. It is
built with Kotlin Multiplatform and Compose Multiplatform.

* [/iosApp](./iosApp/iosApp) contains an iOS application. Even if you’re sharing your UI with Compose Multiplatform,
  you need this entry point for your iOS app. This is also where you should add SwiftUI code for your project.

* [/shared](./shared/src) is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
  - [commonMain](./shared/src/commonMain/kotlin) is for code that’s common for all targets.
  - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name.
    For example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
    the [iosMain](./shared/src/iosMain/kotlin) folder would be the right place for such calls.
    Similarly, if you want to edit the Desktop (JVM) specific part, the [jvmMain](./shared/src/jvmMain/kotlin)
    folder is the appropriate location.

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and options:

- Android app: `./gradlew :androidApp:assembleDebug`
- Desktop app:
  - Hot reload: `./gradlew :desktopApp:hotRun --auto`
  - Standard run: `./gradlew :desktopApp:run`
- iOS app: open the [/iosApp](./iosApp) directory in Xcode and run it from there.

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests: `./gradlew :shared:testAndroidHostTest`
- Desktop tests: `./gradlew :shared:jvmTest`
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

### Code quality

Warnings of the compiler and of Android lint fail the build.

- Code style: `./gradlew ktlintCheck`, and `./gradlew ktlintFormat` to fix it
- Coverage: `./gradlew :shared:koverHtmlReport`

### License

[MIT](./LICENSE). Tippkurve is an unofficial app and not affiliated with Kicktipp.

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…
