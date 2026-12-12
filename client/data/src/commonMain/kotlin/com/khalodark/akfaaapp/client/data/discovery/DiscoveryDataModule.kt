package com.khalodark.akfaaapp.client.data.discovery

import org.koin.dsl.module

/** Koin module of nearby search and technician profiles. Needs the network module. */
val discoveryDataModule = module {
    single<DiscoveryRepository> { RemoteDiscoveryRepository(get()) }
}
