plugins {
    alias(libs.plugins.akfaa.kmp.compose)
}

// Customer features, navigation graph and Koin module.
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(projects.client.feature.auth)
            implementation(projects.client.data)
            api(projects.client.core.designsystem)
            api(projects.client.core.localization)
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
    packageOfResClass = "com.khalodark.akfaaapp.client.customer.resources"
}
