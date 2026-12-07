plugins {
    alias(libs.plugins.akfaa.kmp.compose)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(projects.client.core.common)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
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
    publicResClass = true
    packageOfResClass = "com.khalodark.akfaaapp.client.core.localization.resources"
}
