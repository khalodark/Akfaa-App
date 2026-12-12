package com.khalodark.akfaaapp.client.data.account

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.shared.apicontract.auth.MeResponse
import io.ktor.client.call.body
import io.ktor.client.request.get
import kotlinx.coroutines.CancellationException

/** [AccountRepository] over the backend; a failed read gives no name rather than an error. */
class RemoteAccountRepository(private val api: ApiClient) : AccountRepository {

    override suspend fun displayName(): String? = try {
        api.http.get("api/v1/me").body<MeResponse>().displayName
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
