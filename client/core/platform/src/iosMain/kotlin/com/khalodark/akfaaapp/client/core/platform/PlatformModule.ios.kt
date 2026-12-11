package com.khalodark.akfaaapp.client.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

/** iOS: Keychain items under [appId] and files in the app's Application Support folder. */
@OptIn(ExperimentalForeignApi::class)
actual fun platformModule(appId: String): Module = module {
    single<AppDirectories> {
        AppDirectories {
            val url = NSFileManager.defaultManager.URLForDirectory(
                directory = NSApplicationSupportDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = true,
                error = null,
            )
            checkNotNull(url?.path) { "No Application Support folder" }
        }
    }
    single<SecureStore> { KeychainSecureStore(service = appId) }
}
