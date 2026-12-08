package com.khalodark.akfaaapp.apps.customer

import com.khalodark.akfaaapp.client.core.localization.localizationModule
import com.khalodark.akfaaapp.client.core.platform.platformModule
import com.khalodark.akfaaapp.client.customer.customerModule
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration

/** Keeps this app's Keychain items and desktop files apart from the other apps'. */
const val CUSTOMER_APP_ID = "com.khalodark.akfaaapp.customer"

/** The Customer app's Koin graph. Verified by CustomerKoinGraphTest. */
val customerAppModules: List<Module> = listOf(
    platformModule(CUSTOMER_APP_ID),
    localizationModule,
    customerModule,
)

/** Starts Koin once per process, from the platform entry point. */
fun startCustomerKoin(platformDeclaration: KoinAppDeclaration = {}): KoinApplication = startKoin {
    platformDeclaration()
    modules(customerAppModules)
}
