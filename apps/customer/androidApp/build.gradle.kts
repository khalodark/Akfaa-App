plugins {
    alias(libs.plugins.akfaa.android.application)
}

android {
    defaultConfig {
        applicationId = "com.khalodark.akfaaapp.customer"
    }
}

dependencies {
    implementation(projects.apps.customer)
    implementation(libs.koin.android)
    implementation(libs.compose.ui.tooling.preview)
}
