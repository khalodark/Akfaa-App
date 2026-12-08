package com.khalodark.akfaaapp.client.core.network

/**
 * The local development backend (`./gradlew :backend:app:run`, port 8080) as seen from this platform.
 * Builds use it until the hosted environments and their domain exist (open item O-8).
 */
expect fun developmentApiBaseUrl(): String
