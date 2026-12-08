plugins {
    alias(libs.plugins.akfaa.kmp.compose)
}

// Shared phone and one-time-code sign-in: screens, ViewModels and the session gate (Phase 3).
kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.client.data)
            implementation(projects.client.core.designsystem)
            implementation(projects.client.core.localization)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
        }
    }
}

compose.resources {
    packageOfResClass = "com.khalodark.akfaaapp.client.feature.auth.resources"
}
