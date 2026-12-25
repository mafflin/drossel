plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.spotless)
}

// ./gradlew spotlessApply formats the code, spotlessCheck only checks it. Lines have up to 100
// characters, which .editorconfig repeats for the editor.
spotless {
    val ktfmtVersion = libs.versions.ktfmt.get()
    kotlin {
        target("*/src/**/*.kt")
        ktfmt(ktfmtVersion).kotlinlangStyle()
    }
    kotlinGradle {
        target("*.gradle.kts", "*/*.gradle.kts")
        ktfmt(ktfmtVersion).kotlinlangStyle()
    }
}
