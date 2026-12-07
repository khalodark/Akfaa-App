plugins {
    alias(libs.plugins.akfaa.jvm.library)
}

// Adapters: logging, persistence and vendors (ADR-005, ADR-012).
dependencies {
    implementation(projects.backend.application)

    api(libs.logback.classic)
    implementation(libs.kotlinx.serialization.json)
}
