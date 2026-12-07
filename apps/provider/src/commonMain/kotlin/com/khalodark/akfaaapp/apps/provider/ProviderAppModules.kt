package com.khalodark.akfaaapp.apps.provider

import com.khalodark.akfaaapp.client.provider.providerModule
import com.khalodark.akfaaapp.client.core.localization.localizationModule
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration

/** The Provider app's Koin graph, without platform modules. Verified by ProviderKoinGraphTest. */
val providerAppModules: List<Module> = listOf(
    localizationModule,
    providerModule,
)

/** Starts Koin once per process, from the platform entry point. */
fun startProviderKoin(platformDeclaration: KoinAppDeclaration = {}): KoinApplication = startKoin {
    platformDeclaration()
    modules(providerAppModules)
}
