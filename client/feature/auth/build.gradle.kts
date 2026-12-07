plugins {
    alias(libs.plugins.akfaa.kmp.compose)
}

// Shared OTP sign-in screens and ViewModels (Phase 3).
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.client.data)
            implementation(projects.client.core.designsystem)
            implementation(projects.client.core.localization)
        }
    }
}
