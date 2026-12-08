plugins {
    alias(libs.plugins.akfaa.kmp.library)
}

// expect/actual platform services: secure storage, location, push token, dialler, audio recording.
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.client.core.common)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
