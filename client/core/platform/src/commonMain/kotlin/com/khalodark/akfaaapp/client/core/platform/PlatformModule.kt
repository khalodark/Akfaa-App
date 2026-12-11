package com.khalodark.akfaaapp.client.core.platform

import org.koin.core.module.Module

/** Where an app keeps its own files (preferences, databases). Private to the app on every platform. */
fun interface AppDirectories {
    /** An existing directory for the app's data, as an absolute path. */
    fun dataDirectory(): String
}

/**
 * Koin bindings for [SecureStore] and [AppDirectories] on the current platform. [appId] keeps apps
 * apart where they share storage: the Keychain service on iOS and the data folder on desktop.
 */
expect fun platformModule(appId: String): Module
