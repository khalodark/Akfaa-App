package com.khalodark.akfaaapp.client.data.catalog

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

class RemoteCatalogRepositoryTest {
    private var calls = 0

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): RemoteCatalogRepository {
        val api = ApiClient(ApiConfig("http://backend.test/", "customer"), SessionStore(InMemorySecureStore()), MockEngine { calls++; handler(it) })
        return RemoteCatalogRepository(api)
    }

    private fun MockRequestHandleScope.json(body: String) =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private val twoCategories =
        """{"items":[{"id":"c-1","nameAr":"ثلاجات","nameEn":"Fridge","iconKey":"fridge"},{"id":"c-2","nameAr":"غسالات","nameEn":"Washer","iconKey":"washer"}]}"""

    @Test
    fun `the categories are read with both names`() = runTest {
        val repository = repository { json(twoCategories) }

        assertEquals(
            CatalogResult.Loaded(listOf(ServiceCategory("c-1", "ثلاجات", "Fridge", "fridge"), ServiceCategory("c-2", "غسالات", "Washer", "washer"))),
            repository.categories(),
        )
    }

    @Test
    fun `a loaded catalog is kept for the session, so the second call does not go to the network`() = runTest {
        val repository = repository { json(twoCategories) }

        repository.categories()
        repository.categories()

        assertEquals(1, calls)
    }

    @Test
    fun `a failure is not kept and the next call tries again`() = runTest {
        var fail = true
        val repository = repository { if (fail) throw IOException("offline") else json(twoCategories) }

        assertEquals(CatalogResult.Failed, repository.categories())
        fail = false
        assertEquals(2, (repository.categories() as CatalogResult.Loaded).categories.size)
    }

    @Test
    fun `the name follows the app language`() {
        val fridge = ServiceCategory("c-1", "ثلاجات", "Fridge", "fridge")

        assertEquals("ثلاجات", fridge.name(arabic = true))
        assertEquals("Fridge", fridge.name(arabic = false))
    }
}
