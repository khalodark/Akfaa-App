plugins {
    alias(libs.plugins.akfaa.kmp.compose)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.compose.material3)
        }
    }
}
