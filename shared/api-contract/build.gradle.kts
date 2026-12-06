plugins {
    alias(libs.plugins.akfaa.kmp.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.shared.domain)
            api(libs.kotlinx.serialization.json)
        }
    }
}
