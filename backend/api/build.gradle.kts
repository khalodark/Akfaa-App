plugins {
    alias(libs.plugins.akfaa.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

// HTTP edge: routes, Ktor plugins (request IDs, problem+json errors, idempotency), DTO mapping.
// No business rules.
dependencies {
    implementation(projects.backend.application)
    implementation(projects.shared.apiContract)

    api(libs.ktor.server.core)
    implementation(libs.ktor.server.call.id)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.server.double.receive)
    api(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jwt)
    // Realtime channel (ADR-013).
    api(libs.ktor.server.websockets)

    testImplementation(libs.ktor.server.test.host)
    testImplementation(testFixtures(projects.backend.application))
}
