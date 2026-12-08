package com.khalodark.akfaaapp.client.core.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.java.Java

/** Desktop: the JDK's HTTP client. */
actual fun platformHttpEngine(): HttpClientEngine = Java.create()
