package com.khalodark.akfaaapp.client.data.jobs

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiProblemException
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobPageResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobResponse
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlin.time.Instant

/** [JobsRepository] over the backend API. Nothing is cached yet: offline job lists come with the sync work. */
class RemoteJobsRepository(private val api: ApiClient) : JobsRepository {

    override suspend fun myJobs(cursor: String?): JobsPage = try {
        val page = api.http.get("api/v1/jobs") { cursor?.let { parameter("cursor", it) } }.body<JobPageResponse>()
        JobsPage.Loaded(page.items.mapNotNull { it.toSummary() }, page.nextCursor)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        JobsPage.Failed(if (failure is ApiProblemException) JobsError.Unavailable else JobsError.NoConnection)
    }
}

/** Maps a job from the API; a status this app version does not know yet gives null, so the row is skipped. */
internal fun JobResponse.toSummary(): JobSummary? {
    val known = JobStatus.entries.firstOrNull { it.name == status } ?: return null
    return JobSummary(
        id = id,
        code = code,
        status = known,
        categoryId = categoryId,
        scheduledStart = scheduledStart?.let(Instant::parse),
        total = total?.let { Money(it.fils) },
    )
}
