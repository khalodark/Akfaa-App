package com.khalodark.akfaaapp.client.core.network

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

/** Android: OkHttp. */
actual fun platformHttpEngine(): HttpClientEngine = OkHttp.create()
