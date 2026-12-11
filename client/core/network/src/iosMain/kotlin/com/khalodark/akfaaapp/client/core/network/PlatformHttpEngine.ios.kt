package com.khalodark.akfaaapp.client.core.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin

/** iOS: URLSession through the Darwin engine. */
actual fun platformHttpEngine(): HttpClientEngine = Darwin.create()
