package com.khalodark.akfaaapp.client.data.auth

import org.koin.dsl.module

/** Koin module of the auth data layer. Needs the network and platform modules. */
val authDataModule = module {
    single<AuthRepository> { RemoteAuthRepository(get(), get(), get()) }
}
