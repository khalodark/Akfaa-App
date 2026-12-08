plugins {
    alias(libs.plugins.akfaa.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.client.core.common)
            implementation(projects.client.core.network)
            implementation(projects.client.core.database)
            implementation(projects.client.core.sync)
            implementation(projects.client.core.platform)
        }
        commonTest.dependencies {
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
