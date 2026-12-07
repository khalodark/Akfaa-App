plugins {
    alias(libs.plugins.akfaa.android.application)
}

android {
    defaultConfig {
        applicationId = "com.khalodark.akfaaapp.provider"
    }
}

dependencies {
    implementation(projects.apps.provider)
    implementation(libs.koin.android)
    implementation(libs.compose.ui.tooling.preview)
}
