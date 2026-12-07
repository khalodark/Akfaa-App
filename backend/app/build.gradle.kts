plugins {
    alias(libs.plugins.akfaa.ktor.service)
    alias(libs.plugins.kotlin.serialization)
}

application {
    mainClass.set("com.khalodark.akfaaapp.backend.app.ApplicationKt")
}

dependencies {
    implementation(projects.backend.api)
    implementation(projects.backend.application)
    implementation(projects.backend.infrastructure)
    implementation(libs.koin.ktor)

    testImplementation(testFixtures(projects.backend.infrastructure))
    testImplementation(libs.koin.test)
    testImplementation(libs.kotlinx.serialization.json)
}
