plugins {
    alias(libs.plugins.akfaa.kmp.compose)
}

// Customer features, navigation graph and Koin module.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.client.feature.auth)
            implementation(projects.client.data)
            api(projects.client.core.designsystem)
            api(projects.client.core.localization)
        }
    }
}
