package com.khalodark.akfaaapp.apps.customer

import com.khalodark.akfaaapp.client.customer.customerModule
import com.khalodark.akfaaapp.client.core.localization.localizationModule
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration

/** The Customer app's Koin graph, without platform modules. Verified by CustomerKoinGraphTest. */
val customerAppModules: List<Module> = listOf(
    localizationModule,
    customerModule,
)

/** Starts Koin once per process, from the platform entry point. */
fun startCustomerKoin(platformDeclaration: KoinAppDeclaration = {}): KoinApplication = startKoin {
    platformDeclaration()
    modules(customerAppModules)
}
