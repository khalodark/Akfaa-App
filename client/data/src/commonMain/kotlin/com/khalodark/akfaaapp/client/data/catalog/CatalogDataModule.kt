package com.khalodark.akfaaapp.client.data.catalog

import org.koin.dsl.module

/** Koin module of the service catalog. Needs the network module. */
val catalogDataModule = module {
    single<CatalogRepository> { RemoteCatalogRepository(get()) }
}
