package com.khalodark.akfaaapp.client.data.account

import org.koin.dsl.module

/** Koin module of the account data layer. Needs the network module. */
val accountDataModule = module {
    single<AccountRepository> { RemoteAccountRepository(get()) }
}
