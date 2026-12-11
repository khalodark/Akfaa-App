package com.khalodark.akfaaapp.client.core.network

/** The iOS simulator shares the Mac's network, so the backend is on localhost. */
actual fun developmentApiBaseUrl(): String = "http://localhost:8080/"
