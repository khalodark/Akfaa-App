plugins {
    alias(libs.plugins.akfaa.ktor.service)
}

application {
    mainClass.set("com.khalodark.akfaaapp.backend.app.ApplicationKt")
}

dependencies {
    implementation(projects.backend.api)
    implementation(projects.backend.application)
    implementation(projects.backend.infrastructure)

    testImplementation(libs.kotlinx.serialization.json)
}
