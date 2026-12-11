plugins {
    alias(libs.plugins.akfaa.kmp.library)
    alias(libs.plugins.kotlin.serialization)
}

// Ktor client for the backend API: JSON, bearer tokens with refresh, problem+json errors (ARCHITECTURE.md §3).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.client.core.common)
            api(projects.client.core.platform)
            api(projects.shared.apiContract)
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.auth)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        jvmMain.dependencies {
            implementation(libs.ktor.client.java)
        }
        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
