package com.khalodark.akfaaapp.client.data.account

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.network.SessionStore
import com.khalodark.akfaaapp.client.data.auth.InMemorySecureStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RemoteAccountRepositoryTest {
    private val seen = mutableListOf<HttpRequestData>()

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        RemoteAccountRepository(ApiClient(ApiConfig("http://backend.test/", "customer"), SessionStore(InMemorySecureStore()), MockEngine { seen += it; handler(it) }))

    @Test
    fun `the display name comes from the caller's account`() = runTest {
        val repository = repository {
            respond(
                """{"id":"u-1","phone":"+962791234567","app":"CUSTOMER","roles":["CUSTOMER"],"displayName":"Ahmad Saleh","profileComplete":true}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        assertEquals("Ahmad Saleh", repository.displayName())
        assertEquals("/api/v1/me", seen.single().url.encodedPath)
    }

    @Test
    fun `without a connection there is no name and nothing fails`() = runTest {
        assertNull(repository { throw IOException("offline") }.displayName())
    }
}
