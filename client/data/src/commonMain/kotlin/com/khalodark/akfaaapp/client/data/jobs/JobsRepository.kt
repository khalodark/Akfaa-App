package com.khalodark.akfaaapp.client.data.jobs

import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant

/** One row of the signed-in user's job list: what the "My requests" screen shows. */
data class JobSummary(
    val id: String,
    val code: String,
    val status: JobStatus,
    val categoryId: String,
    val scheduledStart: Instant?,
    val total: Money?,
)

/** Why a jobs call failed, in the words the screens need. */
enum class JobsError { NoConnection, Unavailable }

/** The answer to one page of the job list. */
sealed interface JobsPage {
    /** A page of jobs, newest first; [nextCursor] is null on the last page. */
    data class Loaded(val items: List<JobSummary>, val nextCursor: String?) : JobsPage

    /** The page could not be read. */
    data class Failed(val error: JobsError) : JobsPage
}

/** The signed-in user's jobs. The backend decides which jobs are theirs (API.md, `GET /jobs`). */
interface JobsRepository {
    /** Reads one page of the user's jobs; pass the last page's `nextCursor` for the next one. */
    suspend fun myJobs(cursor: String?): JobsPage
}
