plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.spotless)
    alias(libs.plugins.detekt)
}

// Some rules need type information, so each module's detekt task runs its typed tasks instead.
subprojects {
    apply(plugin = "dev.detekt")
    detekt {
        source.setFrom()
        config.setFrom(rootProject.file("detekt.yml"))
    }
}

// Lines have up to 100 characters, which .editorconfig repeats for the editor.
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
