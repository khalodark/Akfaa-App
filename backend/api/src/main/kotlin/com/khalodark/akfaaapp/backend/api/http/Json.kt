package com.khalodark.akfaaapp.backend.api.http

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import kotlinx.serialization.json.Json

/** API JSON: camelCase, and unknown fields are ignored so additive changes stay compatible (API.md §1). */
val ApiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}

fun Application.installJson() {
    install(ContentNegotiation) { json(ApiJson) }
}
