plugins {
    alias(libs.plugins.akfaa.jvm.library)
    `java-test-fixtures`
}

// Adapters: logging, persistence and vendors (ADR-005, ADR-012).
// Test fixtures provide scratch PostgreSQL databases for the backend's integration tests.
dependencies {
    implementation(projects.backend.application)
    runtimeOnly(projects.backend.migrations)

    api(libs.logback.classic)
    implementation(libs.kotlinx.serialization.json)

    api(libs.hikaricp)
    implementation(libs.flyway.core)
    runtimeOnly(libs.flyway.database.postgresql)
    runtimeOnly(libs.postgresql)
    implementation(libs.exposed.core)
    api(libs.exposed.jdbc)
    implementation(libs.exposed.java.time)
    implementation(libs.exposed.json)
    implementation(libs.sentry)

    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)

    testImplementation(testFixtures(projects.backend.application))

    testFixturesImplementation(libs.hikaricp)
    testFixturesRuntimeOnly(libs.postgresql)
}
