package com.khalodark.akfaaapp.apps.provider

import com.khalodark.akfaaapp.client.core.localization.localizationModule
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.network.developmentApiBaseUrl
import com.khalodark.akfaaapp.client.core.network.networkModule
import com.khalodark.akfaaapp.client.core.platform.platformModule
import com.khalodark.akfaaapp.client.data.auth.authDataModule
import com.khalodark.akfaaapp.client.feature.auth.authFeatureModule
import com.khalodark.akfaaapp.client.provider.providerModule
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration

/** Keeps this app's Keychain items and desktop files apart from the other apps'. */
const val PROVIDER_APP_ID = "com.khalodark.akfaaapp.provider"

/** The Provider app's Koin graph. Verified by ProviderKoinGraphTest. */
val providerAppModules: List<Module> = listOf(
    platformModule(PROVIDER_APP_ID),
    networkModule(ApiConfig(baseUrl = developmentApiBaseUrl(), app = "provider")),
    authDataModule,
    authFeatureModule,
    localizationModule,
    providerModule,
)

/** Starts Koin once per process, from the platform entry point. */
fun startProviderKoin(platformDeclaration: KoinAppDeclaration = {}): KoinApplication = startKoin {
    platformDeclaration()
    modules(providerAppModules)
}
