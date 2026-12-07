plugins {
    alias(libs.plugins.akfaa.jvm.library)
}

// Thin route handlers and DTO mapping. No business rules.
dependencies {
    implementation(projects.backend.application)
    implementation(projects.shared.apiContract)
}
