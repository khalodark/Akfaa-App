plugins {
    alias(libs.plugins.akfaa.jvm.compose)
}

// Admin-only features (JVM desktop): dashboard, providers, jobs, ledger, settings.
dependencies {
    implementation(projects.client.feature.auth)
    implementation(projects.client.data)
    api(projects.client.core.designsystem)
    api(projects.client.core.localization)
}
