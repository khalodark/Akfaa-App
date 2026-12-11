package com.khalodark.akfaaapp.apps.admindesktop

import com.khalodark.akfaaapp.client.admin.adminModule
import com.khalodark.akfaaapp.client.core.localization.localizationModule
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.network.developmentApiBaseUrl
import com.khalodark.akfaaapp.client.core.network.networkModule
import com.khalodark.akfaaapp.client.core.platform.platformModule
import com.khalodark.akfaaapp.client.data.auth.authDataModule
import com.khalodark.akfaaapp.client.feature.auth.authFeatureModule
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module

/** Keeps this app's Keychain items and desktop files apart from the other apps'. */
const val ADMIN_APP_ID = "com.khalodark.akfaaapp.admin"

/** The admin desktop app's Koin graph. Verified by AdminKoinGraphTest. */
val adminAppModules: List<Module> = listOf(
    platformModule(ADMIN_APP_ID),
    networkModule(ApiConfig(baseUrl = developmentApiBaseUrl(), app = "admin")),
    authDataModule,
    authFeatureModule,
    localizationModule,
    adminModule,
)

/** Starts Koin with the admin desktop's modules. Called once, before the first window opens. */
fun startAdminKoin(): KoinApplication = startKoin {
    modules(adminAppModules)
}
