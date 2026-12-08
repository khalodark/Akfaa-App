package com.khalodark.akfaaapp.client.core.network

import io.ktor.client.engine.HttpClientEngine
import org.koin.dsl.module

/** The HTTP engine of the current platform: OkHttp on Android, Darwin (URLSession) on iOS, the JDK client on desktop. */
expect fun platformHttpEngine(): HttpClientEngine

/** Koin module for the API client and the session store. Needs the platform module's SecureStore. */
fun networkModule(config: ApiConfig) = module {
    single { SessionStore(get()) }
    single { ApiClient(config, get(), platformHttpEngine()) }
}
