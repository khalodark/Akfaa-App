package com.khalodark.akfaaapp.client.data.catalog

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.shared.apicontract.catalog.CategoryListResponse
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [CatalogRepository] over the backend. The catalog rarely changes, so the first successful answer is
 * kept in memory until the app restarts; failures are not kept.
 */
class RemoteCatalogRepository(private val api: ApiClient) : CatalogRepository {
    private val lock = Mutex()
    private var cached: CatalogResult.Loaded? = null

    override suspend fun categories(): CatalogResult = lock.withLock {
        cached ?: fetch().also { if (it is CatalogResult.Loaded) cached = it }
    }

    private suspend fun fetch(): CatalogResult = try {
        val items = api.http.get("api/v1/categories").body<CategoryListResponse>().items
        CatalogResult.Loaded(items.map { ServiceCategory(it.id, it.nameAr, it.nameEn, it.iconKey) })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        CatalogResult.Failed
    }
}
