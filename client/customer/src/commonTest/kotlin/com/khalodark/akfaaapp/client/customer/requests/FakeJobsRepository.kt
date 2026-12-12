package com.khalodark.akfaaapp.client.customer.requests

import com.khalodark.akfaaapp.client.data.jobs.JobSummary
import com.khalodark.akfaaapp.client.data.jobs.JobsPage
import com.khalodark.akfaaapp.client.data.jobs.JobsRepository
import com.khalodark.akfaaapp.shared.domain.job.JobStatus

/** Answers job list calls from a queue of prepared pages and records the cursors asked for. */
class FakeJobsRepository(vararg pages: JobsPage) : JobsRepository {
    private val answers = ArrayDeque(pages.toList())
    val cursors = mutableListOf<String?>()

    /** Queues the answer to the next call. */
    fun enqueue(page: JobsPage) = answers.addLast(page)

    override suspend fun myJobs(cursor: String?): JobsPage {
        cursors += cursor
        return answers.removeFirst()
    }
}

/** A job row for tests. */
fun summary(id: String, status: JobStatus = JobStatus.SCHEDULED) =
    JobSummary(id = id, code = "FX-$id", status = status, categoryId = "cat-washer", scheduledStart = null, total = null)
