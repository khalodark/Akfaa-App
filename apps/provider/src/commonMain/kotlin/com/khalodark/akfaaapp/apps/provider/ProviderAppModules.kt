package com.khalodark.akfaaapp.apps.provider

import com.khalodark.akfaaapp.client.core.localization.localizationModule
import com.khalodark.akfaaapp.client.core.platform.platformModule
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
    localizationModule,
    providerModule,
)

/** Starts Koin once per process, from the platform entry point. */
fun startProviderKoin(platformDeclaration: KoinAppDeclaration = {}): KoinApplication = startKoin {
    platformDeclaration()
    modules(providerAppModules)
}
