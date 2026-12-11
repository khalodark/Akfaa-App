package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import kotlin.uuid.Uuid

/** A job as one caller sees it: who they are on it, its proposals, quotes and timeline. */
data class JobDetail(
    val job: Job,
    val viewer: JobActor,
    val proposals: List<Proposal>,
    val quotes: List<Quote>,
    val timeline: List<StatusChange>,
)

/** One page of a job list; [nextCursor] is null on the last page. */
data class JobPage(val items: List<Job>, val nextCursor: Uuid?)

/** Read side of jobs: lists and detail, limited to what the caller may see (API.md §3). */
class JobQueries(private val deps: JobDeps) {

    /** The caller's jobs, newest first. [cursor] is the last job ID of the previous page. */
    suspend fun list(principal: Principal, status: JobStatus?, cursor: Uuid?, limit: Int): JobOutcome<JobPage> {
        val filter = filterFor(principal) ?: return JobOutcome.Forbidden
        val items = deps.jobs.list(filter.copy(status = status), cursor, limit + 1)
        val page = items.take(limit)
        return JobOutcome.Done(JobPage(page, page.lastOrNull()?.id?.takeIf { items.size > limit }))
    }

    /** The job's detail, or not-found when the caller may not see it. */
    suspend fun detail(principal: Principal, jobId: Uuid): JobOutcome<JobDetail> {
        val job = deps.jobs.findById(jobId) ?: return JobOutcome.NotFound
        val viewer = deps.access.actorFor(principal, job) ?: return JobOutcome.NotFound
        return JobOutcome.Done(JobDetail(job, viewer, deps.proposals.forJob(job.id), deps.quotes.forJob(job.id), deps.jobs.history(job.id)))
    }

    /** Which jobs the caller may list: their own as customer, their provider's as owner, assigned ones as worker, all as admin. */
    private suspend fun filterFor(principal: Principal): JobListFilter? = when (principal.app) {
        ClientApp.ADMIN -> JobListFilter().takeIf { principal.isAdmin() }
        ClientApp.CUSTOMER -> JobListFilter(customerId = principal.userId).takeIf { Role.CUSTOMER in principal.roles }
        ClientApp.PROVIDER -> deps.providers.membership(principal.userId)?.let { membership ->
            if (membership.owner && Role.PROVIDER_OWNER in principal.roles) JobListFilter(providerId = membership.providerId)
            else JobListFilter(workerId = principal.userId)
        }
    }
}

/** The admin queues: open late checks and open disputes, and the job each belongs to. */
class AdminQueries(private val deps: JobDeps) {

    /** Open late checks, oldest first. */
    suspend fun lateChecks(principal: Principal): JobOutcome<List<LateCheck>> =
        if (principal.isAdmin()) JobOutcome.Done(deps.lateChecks.openChecks().sortedBy { it.openedAt }) else JobOutcome.Forbidden

    /** Open disputes, oldest first. */
    suspend fun disputes(principal: Principal): JobOutcome<List<Dispute>> =
        if (principal.isAdmin()) JobOutcome.Done(deps.disputes.openDisputes()) else JobOutcome.Forbidden

    /** The job of an open late check, or null (also for non-admins). */
    suspend fun lateCheckJob(principal: Principal, checkId: Uuid): Uuid? =
        if (principal.isAdmin()) deps.lateChecks.openChecks().firstOrNull { it.id == checkId }?.jobId else null

    /** The job of an open dispute, or null (also for non-admins). */
    suspend fun disputeJob(principal: Principal, disputeId: Uuid): Uuid? =
        if (principal.isAdmin()) deps.disputes.openDisputes().firstOrNull { it.id == disputeId }?.jobId else null
}
