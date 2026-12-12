package com.khalodark.akfaaapp.client.data.jobs

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.data.auth.InMemorySecureStore
import com.khalodark.akfaaapp.client.core.network.SessionStore
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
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
import kotlin.time.Instant

class RemoteJobsRepositoryTest {
    private val seen = mutableListOf<HttpRequestData>()

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): RemoteJobsRepository {
        val api = ApiClient(ApiConfig("http://backend.test/", "customer"), SessionStore(InMemorySecureStore()), MockEngine { seen += it; handler(it) })
        return RemoteJobsRepository(api)
    }

    private fun MockRequestHandleScope.json(body: String) =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun job(id: String, status: String, extra: String = "") =
        """{"id":"$id","code":"FX-$id","status":"$status","customerId":"c-1","categoryId":"cat-washer","discount":{"fils":0},"owedFee":{"fils":0},"version":1$extra}"""

    @Test
    fun `my jobs are read newest first with the next cursor`() = runTest {
        val repository = repository {
            json("""{"items":[${job("2", "SCHEDULED", ""","scheduledStart":"2026-12-14T09:00:00Z","total":{"fils":45500}""")},${job("1", "PAID")}],"nextCursor":"next-1"}""")
        }

        val page = repository.myJobs(cursor = null)

        assertEquals(
            JobsPage.Loaded(
                listOf(
                    JobSummary("2", "FX-2", JobStatus.SCHEDULED, "cat-washer", Instant.parse("2026-12-14T09:00:00Z"), Money(45_500)),
                    JobSummary("1", "FX-1", JobStatus.PAID, "cat-washer", scheduledStart = null, total = null),
                ),
                nextCursor = "next-1",
            ),
            page,
        )
        assertEquals("/api/v1/jobs", seen.single().url.encodedPath)
        assertEquals(null, seen.single().url.parameters["cursor"])
    }

    @Test
    fun `the next page is asked for with the cursor`() = runTest {
        val repository = repository { json("""{"items":[]}""") }

        val page = repository.myJobs(cursor = "next-1")

        assertEquals(JobsPage.Loaded(emptyList(), nextCursor = null), page)
        assertEquals("next-1", seen.single().url.parameters["cursor"])
    }

    @Test
    fun `a job in a status this app does not know yet is skipped instead of failing the list`() = runTest {
        val repository = repository { json("""{"items":[${job("3", "SOMETHING_NEW")},${job("1", "PAID")}]}""") }

        val page = repository.myJobs(cursor = null) as JobsPage.Loaded

        assertEquals(listOf("1"), page.items.map { it.id })
    }

    @Test
    fun `no connection is reported as such`() = runTest {
        val repository = repository { throw IOException("offline") }

        assertEquals(JobsPage.Failed(JobsError.NoConnection), repository.myJobs(cursor = null))
    }

    @Test
    fun `a server error is reported as unavailable`() = runTest {
        val repository = repository {
            respond(
                """{"type":"/problems/internal","title":"t","status":500,"code":"internal"}""",
                HttpStatusCode.InternalServerError,
                headersOf(HttpHeaders.ContentType, "application/problem+json"),
            )
        }

        assertEquals(JobsPage.Failed(JobsError.Unavailable), repository.myJobs(cursor = null))
    }
}
