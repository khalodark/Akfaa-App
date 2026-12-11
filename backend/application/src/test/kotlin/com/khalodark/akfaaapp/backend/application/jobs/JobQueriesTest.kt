package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/** Who sees which jobs (API.md §3), the job detail, and the admin queues. */
class JobQueriesTest {
    private val world = JobWorld()
    private val now get() = world.clock.now()
    private val request = RequestVisit(world.deps)
    private val accept = AcceptProposal(world.deps)
    private val assign = AssignWorker(world.deps)
    private val queries = JobQueries(world.deps)
    private val admin = AdminQueries(world.deps)

    private suspend fun job(provider: ProviderAccount = world.company): Job =
        (request(world.customer, VisitRequest(provider.id, world.category, "Khalda", world.home, null, now + 2.days)) as JobOutcome.Done).value

    private fun ids(outcome: JobOutcome<JobPage>) = assertIs<JobOutcome.Done<JobPage>>(outcome).value.items.map { it.id }

    @Test
    fun `each caller lists only the jobs they may see, newest first`() = runTest {
        val first = job()
        val second = job(world.freelancer)
        val third = job()
        accept(world.owner, third.id, world.proposals.pending(third.id)!!.id)
        assign(world.owner, third.id, world.worker.userId)

        assertEquals(listOf(third.id, second.id, first.id), ids(queries.list(world.customer, null, null, 20)))
        assertEquals(emptyList(), ids(queries.list(world.otherCustomer, null, null, 20)))
        assertEquals(listOf(third.id, first.id), ids(queries.list(world.owner, null, null, 20)))
        assertEquals(listOf(third.id), ids(queries.list(world.worker, null, null, 20)))
        assertEquals(listOf(third.id, second.id, first.id), ids(queries.list(world.admin, null, null, 20)))
        assertEquals(listOf(third.id), ids(queries.list(world.admin, JobStatus.WORKER_ASSIGNED, null, 20)))
    }

    @Test
    fun `pages follow the cursor and say when there are no more`() = runTest {
        val jobs = (1..3).map { job() }
        val page = assertIs<JobOutcome.Done<JobPage>>(queries.list(world.customer, null, null, 2)).value
        assertEquals(listOf(jobs[2].id, jobs[1].id), page.items.map { it.id })
        assertEquals(jobs[1].id, page.nextCursor)
        val last = assertIs<JobOutcome.Done<JobPage>>(queries.list(world.customer, null, page.nextCursor, 2)).value
        assertEquals(listOf(jobs[0].id), last.items.map { it.id })
        assertNull(last.nextCursor)
    }

    @Test
    fun `the detail shows proposals, quotes and the timeline to the parties only`() = runTest {
        val job = job()
        val detail = assertIs<JobOutcome.Done<JobDetail>>(queries.detail(world.owner, job.id)).value
        assertEquals(job.id, detail.job.id)
        assertEquals(JobActor.PROVIDER_OWNER, detail.viewer)
        assertEquals(1, detail.proposals.size)
        assertEquals(listOf(JobStatus.REQUESTED), detail.timeline.map { it.to })
        assertEquals(JobOutcome.NotFound, queries.detail(world.otherCustomer, job.id))
        assertEquals(JobOutcome.NotFound, queries.detail(world.customer, Uuid.generateV7()))
    }

    @Test
    fun `admins see open late checks and disputes and find them by ID`() = runTest {
        val job = job(world.freelancer)
        accept(world.freelancerOwner, job.id, world.proposals.pending(job.id)!!.id)
        world.clock.advanceBy(2.days + 31.minutes)
        ReportProviderNoShow(world.deps)(world.customer, job.id)
        val check = world.lateChecks.checks.single()

        assertEquals(listOf(check), assertIs<JobOutcome.Done<List<LateCheck>>>(admin.lateChecks(world.admin)).value)
        assertEquals(job.id, admin.lateCheckJob(world.admin, check.id))
        assertEquals(JobOutcome.Forbidden, admin.lateChecks(world.owner))

        OpenDispute(world.deps)(world.customer, job.id, "No show and no answer")
        val dispute = world.disputes.disputes.single()
        assertEquals(listOf(dispute), assertIs<JobOutcome.Done<List<Dispute>>>(admin.disputes(world.admin)).value)
        assertEquals(job.id, admin.disputeJob(world.admin, dispute.id))
        assertNull(admin.disputeJob(world.customer, dispute.id))
    }
}
