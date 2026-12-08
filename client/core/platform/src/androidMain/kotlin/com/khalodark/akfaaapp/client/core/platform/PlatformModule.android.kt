package com.khalodark.akfaaapp.client.core.platform

import android.content.Context
import org.koin.core.module.Module
import org.koin.dsl.module

/** Android: the app sandbox already separates apps, so [appId] is not needed. Needs the Koin Android context. */
actual fun platformModule(appId: String): Module = module {
    single<AppDirectories> { AppDirectories { get<Context>().filesDir.absolutePath } }
    single<SecureStore> { KeystoreSecureStore(get()) }
}
