package com.khalodark.akfaaapp.client.core.network

/** The Android emulator reaches the host machine at 10.0.2.2. A physical phone needs the host's LAN address. */
actual fun developmentApiBaseUrl(): String = "http://10.0.2.2:8080/"
