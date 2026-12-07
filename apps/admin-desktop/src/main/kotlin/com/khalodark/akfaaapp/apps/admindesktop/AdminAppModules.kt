package com.khalodark.akfaaapp.apps.admindesktop

import com.khalodark.akfaaapp.client.admin.adminModule
import com.khalodark.akfaaapp.client.core.localization.localizationModule
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module

/** The admin desktop app's Koin graph. Verified by AdminKoinGraphTest. */
val adminAppModules: List<Module> = listOf(
    localizationModule,
    adminModule,
)

fun startAdminKoin(): KoinApplication = startKoin {
    modules(adminAppModules)
}
