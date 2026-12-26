plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.sonarqube)
}

// ktlint (code style and rules: .editorconfig) runs as its CLI, like in kirc: the Gradle plugins only support ktlint 1.x,
// whose parser does not know the syntax of Kotlin 2.5.
allprojects {
    val ktlint = configurations.create("ktlint") {
        isCanBeConsumed = false
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
            attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
            attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
        }
    }
    dependencies { ktlint(rootProject.libs.ktlint.cli) }
    val patterns = listOf("*.gradle.kts") + if (this == rootProject) emptyList() else listOf("src/**/*.kt")
    val sources = fileTree(projectDir) { include(patterns) }
    fun registerKtlint(name: String, format: Boolean) = tasks.register<JavaExec>(name) {
        group = if (format) "formatting" else "verification"
        description = if (format) "Fixes the ktlint violations it can in the Kotlin sources." else "Checks the Kotlin sources with ktlint."
        classpath = ktlint
        mainClass = "io.github.ktlint.core.Main"
        workingDir = projectDir
        inputs.files(sources).withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.files(rootProject.file(".editorconfig")).withPathSensitivity(PathSensitivity.RELATIVE)
        val report = layout.buildDirectory.file("reports/ktlint/$name.txt").get().asFile
        if (!format) outputs.file(report)
        args("--relative", "--reporter=plain")
        args(if (format) "-F" else "--reporter=plain,output=${report.absolutePath}")
        args(patterns)
    }
    registerKtlint("ktlintCheck", format = false)
    registerKtlint("ktlintFormat", format = true)
}

// SonarQube Cloud, like in kirc (CI: ./gradlew sonar after koverXmlReport, SONAR_TOKEN from the environment, which GitHub gets for every run). Waiting for
// the quality gate makes the build fail when the gate does.
sonar {
    properties {
        property("sonar.host.url", "https://sonarcloud.io")
        property("sonar.organization", "cmdjulian")
        property("sonar.projectKey", "cmdjulian_Tippkurve")
        property("sonar.projectVersion", providers.gradleProperty("appVersion").get())
        property("sonar.sourceEncoding", "UTF-8")
        property("sonar.qualitygate.wait", true)
        // As in kirc: no checksums and lock files for dependencies. They differ between the systems that build the app,
        // and all versions are fixed in libs.versions.toml.
        property("sonar.issue.ignore.multicriteria", "verification,lock")
        property("sonar.issue.ignore.multicriteria.verification.ruleKey", "kotlin:S6474")
        property("sonar.issue.ignore.multicriteria.verification.resourceKey", "**/*")
        property("sonar.issue.ignore.multicriteria.lock.ruleKey", "text:S8569")
        property("sonar.issue.ignore.multicriteria.lock.resourceKey", "**/*")
        // Unit tests reach the logic, but neither what a screen looks like nor what only a real device offers.
        val untested = listOf("App", "*Screen", "*Sheet", "*Panel", "*Dialog", "*Tabs", "*Tab", "*Input", "*.jvm") +
            listOf("Navigation", "NavLayout", "BonusCards", "CommunityPicker", "MatchdayPager", "MatchdaySwitcher", "SaveStatusLine")
        property("sonar.coverage.exclusions", untested.map { "**/$it.kt" } + listOf("**/ui/**", "**/androidMain/**", "**/iosMain/**", "**/desktopApp/**", "**/androidApp/**", "src/main/**"))
    }
}

project(":shared") {
    sonar {
        properties {
            property("sonar.coverage.jacoco.xmlReportPaths", layout.buildDirectory.file("reports/kover/report.xml").get().asFile.absolutePath)
            property("sonar.junit.reportPaths", layout.buildDirectory.dir("test-results/jvmTest").get().asFile.absolutePath)
        }
    }
}
