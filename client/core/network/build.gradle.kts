plugins {
    alias(libs.plugins.akfaa.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.client.core.common)
            api(projects.shared.apiContract)
            implementation(libs.ktor.client.core)
        }
    }
}
