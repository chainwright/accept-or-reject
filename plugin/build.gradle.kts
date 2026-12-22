import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.changelog")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.zxing:core:3.5.3")   // QR of the visitor's bot on the result screen (offline, no hosting); pinned

    // IntelliJ Platform Gradle Plugin Dependencies Extension - read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-dependencies-extension.html
    intellijPlatform {
        intellijIdea("2026.2.5")
        bundledModule("intellij.platform.vcs.impl")   // AnnotateToggleAction: IntelliJ's own Annotate gutter on the champion's code (BoothAnnotate)
        testFramework(TestFrameworkType.Platform)
    }
}

// break-it bench (bench/bench.js): the Kotlin half writes its cases to -PaorBenchOut and reads the long run from -PaorBenchIn
tasks.named<Test>("test") {
    providers.gradleProperty("aorBenchOut").orNull?.let { systemProperty("aor.bench.out", it) }
    providers.gradleProperty("aorBenchIn").orNull?.let { systemProperty("aor.bench.in", it) }
    // offscreen frames for a human look go to AOR_TEST_SHOTS (the platform test task does not pass the shell's env on by itself)
    providers.environmentVariable("AOR_TEST_SHOTS").orNull?.let { environment("AOR_TEST_SHOTS", it) }
}

// Spike 3 (07.12): headless check of the Accept path — open a project, auto-open the round, Robot-click a button.
tasks.named<org.jetbrains.intellij.platform.gradle.tasks.RunIdeTask>("runIde") {
    // read here, not inside the provider: a provider that holds the build script breaks the configuration cache and ends the run in BUILD FAILED
    val flags = listOfNotNull(
        "-Djb.privacy.policy.text=<!--999.999-->", "-Djb.consents.confirmation.enabled=false",
        "-Didea.trust.all.projects=true", "-Didea.initially.ask.config=never", "-Dide.show.tips.on.startup.default.value=false",
        providers.gradleProperty("aorAutoplay").orNull?.let { "-Daor.autoplay=$it" },
        providers.gradleProperty("aorShots").orNull?.let { "-Daor.shots=$it" },
        providers.gradleProperty("aorHome").orNull?.let { "-Daor.home=$it" },
        providers.gradleProperty("aorKiosk").orNull?.let { "-Daor.kiosk=$it" },
        providers.gradleProperty("aorFrame").orNull?.let { "-Daor.frame=$it" },
        providers.gradleProperty("aorLocktest").orNull?.let { "-Daor.locktest=$it" },
        providers.gradleProperty("aorNolock").orNull?.let { "-Daor.nolock=$it" },
        providers.gradleProperty("aorExittest").orNull?.let { "-Daor.exittest=$it" },
        providers.gradleProperty("aorMonkey").orNull?.let { "-Daor.monkey=$it" },
        providers.gradleProperty("aorEndwait").orNull?.let { "-Daor.endwait=$it" },
        providers.gradleProperty("aorRecord").orNull?.let { "-Daor.record=$it" },
        providers.gradleProperty("aorRecordMs").orNull?.let { "-Daor.recordMs=$it" },
        providers.gradleProperty("aorRecordScale").orNull?.let { "-Daor.recordScale=$it" },
        providers.gradleProperty("aorFilm").orNull?.let { "-Daor.film=$it" },
        providers.gradleProperty("aorWallStampMs").orNull?.let { "-Daor.wallStampMs=$it" },
        "-Daor.open=true",   // the game opens by itself; an installed plugin waits for Tools > Accept or Reject: Booth Mode
    )
    jvmArgumentProviders += CommandLineArgumentProvider { flags }
    providers.gradleProperty("aorProject").orNull?.let { args(listOf(it)) }
    providers.environmentVariable("JUNIE_TOKEN").orNull?.let { environment("JUNIE_TOKEN", it) }
}
