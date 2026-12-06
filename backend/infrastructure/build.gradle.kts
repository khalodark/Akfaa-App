plugins {
    alias(libs.plugins.akfaa.jvm.library)
}

// Adapters for persistence and vendors. Exposed, HikariCP and Flyway arrive in Phase 2 (ADR-005).
dependencies {
    implementation(projects.backend.application)
}
