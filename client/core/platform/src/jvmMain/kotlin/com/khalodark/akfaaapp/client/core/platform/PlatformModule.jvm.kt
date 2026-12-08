package com.khalodark.akfaaapp.client.core.platform

import org.koin.core.module.Module
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Desktop: files under the OS's per-user application data folder, in a folder per app. */
actual fun platformModule(appId: String): Module = module {
    val dataDirectory = desktopDataDirectory(appId)
    single<AppDirectories> { AppDirectories { Files.createDirectories(dataDirectory).toString() } }
    single<SecureStore> { EncryptedFileSecureStore(dataDirectory.resolve("secure")) }
}

/** `%APPDATA%` on Windows, `~/Library/Application Support` on macOS, `$XDG_DATA_HOME` or `~/.local/share` elsewhere. */
internal fun desktopDataDirectory(appId: String): Path {
    val home = Paths.get(System.getProperty("user.home"))
    val os = System.getProperty("os.name").lowercase()
    val base = when {
        "win" in os -> System.getenv("APPDATA")?.let(Paths::get) ?: home.resolve("AppData/Roaming")
        "mac" in os -> home.resolve("Library/Application Support")
        else -> System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }?.let(Paths::get) ?: home.resolve(".local/share")
    }
    return base.resolve("Akfaa").resolve(appId)
}
