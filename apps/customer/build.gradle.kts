import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

plugins {
    alias(libs.plugins.akfaa.kmp.compose)
}

// Shared Customer app root: Koin graph, theme, language environment. Android shell: ./androidApp. iOS shell: ./iosApp.
kotlin {
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "CustomerApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.client.customer)
            implementation(projects.client.core.platform)
            implementation(projects.client.core.network)
            implementation(projects.client.data)
            implementation(projects.client.feature.auth)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.androidx.lifecycle.runtime.compose)
        }
        jvmTest.dependencies {
            implementation(libs.koin.test)
        }
    }
}
