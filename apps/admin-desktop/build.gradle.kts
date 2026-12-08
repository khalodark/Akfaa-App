plugins {
    alias(libs.plugins.akfaa.desktop.application)
}

dependencies {
    implementation(projects.client.admin)
    implementation(projects.client.core.platform)
    implementation(projects.client.core.network)
    implementation(projects.client.data)
    implementation(projects.client.feature.auth)
    implementation(libs.koin.compose)
    implementation(libs.koin.compose.viewmodel)
    testImplementation(libs.koin.test)
}

compose.desktop {
    application {
        mainClass = "com.khalodark.akfaaapp.apps.admindesktop.MainKt"
        nativeDistributions {
            packageName = "AkfaaAdmin"
            description = "AkfaaApp management console"
            vendor = "Akfaa"
            macOS {
                bundleID = "com.khalodark.akfaaapp.admin"
            }
        }
    }
}
