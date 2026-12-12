package com.khalodark.akfaaapp.backend.application.realtime

import com.khalodark.akfaaapp.backend.application.jobs.AcceptProposal
import com.khalodark.akfaaapp.backend.application.jobs.AssignWorker
import com.khalodark.akfaaapp.backend.application.jobs.ChatDeps
import com.khalodark.akfaaapp.backend.application.jobs.FieldEvent
import com.khalodark.akfaaapp.backend.application.jobs.FieldEventType
import com.khalodark.akfaaapp.backend.application.jobs.Job
import com.khalodark.akfaaapp.backend.application.jobs.JobDeps
import com.khalodark.akfaaapp.backend.application.jobs.JobOutcome
import com.khalodark.akfaaapp.backend.application.jobs.JobWorld
import com.khalodark.akfaaapp.backend.application.jobs.MessageKind
import com.khalodark.akfaaapp.backend.application.jobs.NewMessage
import com.khalodark.akfaaapp.backend.application.jobs.RecordJobEvent
import com.khalodark.akfaaapp.backend.application.jobs.RequestVisit
import com.khalodark.akfaaapp.backend.application.jobs.SendMessage
import com.khalodark.akfaaapp.backend.application.jobs.VisitRequest
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

/** The realtime hub: who receives job updates, chat messages and live location (M5). */
class RealtimeHubTest {
    private val world = JobWorld()
    private val hub = RealtimeHub(world.jobs, world.providers, world.clock)

    /** The world wired the way the app wires it: job and chat events go through the hub. */
    private val deps = JobDeps(
        world.deps.transactor, world.jobs, world.proposals, world.quotes, world.ledger, world.lateChecks, world.disputes,
        world.ratings, world.providers, world.deps.settings, hub, world.audit, world.messages, world.clock,
    )
    private val chat = ChatDeps(deps, world.chat, world.media, world.blobs, hub, world.notifier)

    private suspend fun scheduledCompanyJob(): Job {
        val request = VisitRequest(world.company.id, world.category, "Khalda", world.home, null, world.clock.now() + 1.days)
        val job = assertIs<JobOutcome.Done<Job>>(RequestVisit(deps)(world.customer, request)).value
        return assertIs<JobOutcome.Done<Job>>(AcceptProposal(deps)(world.owner, job.id, world.proposals.pending(job.id)!!.id)).value
    }

    private fun RealtimeConnection.drain(): List<RealtimeEvent> = buildList {
        while (true) add(events.tryReceive().getOrNull() ?: break)
    }

    @Test
    fun `job updates reach the customer the owner and the assigned worker but nobody else`() = runTest {
        val customer = hub.connect(world.customer)
        val owner = hub.connect(world.owner)
        val worker = hub.connect(world.worker)
        val stranger = hub.connect(world.otherCustomer)

        val job = scheduledCompanyJob()
        AssignWorker(deps)(world.owner, job.id, world.worker.userId)

        assertEquals(listOf(JobStatus.REQUESTED, JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED), customer.drain().map { (it as RealtimeEvent.JobUpdated).job.status })
        assertEquals(3, owner.drain().size)
        assertEquals(listOf(JobStatus.WORKER_ASSIGNED), worker.drain().map { (it as RealtimeEvent.JobUpdated).job.status })
        assertEquals(emptyList(), stranger.drain())
    }

    @Test
    fun `admins in the admin app receive every job update`() = runTest {
        val admin = hub.connect(world.admin)
        scheduledCompanyJob()
        assertEquals(2, admin.drain().size)
    }

    @Test
    fun `chat messages reach the other people on the job and a closed connection gets nothing`() = runTest {
        val job = scheduledCompanyJob()
        val customer = hub.connect(world.customer)
        val owner = hub.connect(world.owner)
        val ownerPhone = hub.connect(world.owner)
        hub.disconnect(ownerPhone)

        SendMessage(chat)(world.customer, job.id, NewMessage(Uuid.generateV7(), MessageKind.TEXT, body = "See you tomorrow"))

        assertEquals("See you tomorrow", (owner.drain().single() as RealtimeEvent.MessageNew).message.body)
        assertIs<RealtimeEvent.MessageNew>(customer.drain().single(), "the sender's other devices stay in sync")
        assertTrue(ownerPhone.events.isClosedForReceive)
    }

    @Test
    fun `live location goes only to the job's customer and only while the provider is on the way`() = runTest {
        val job = scheduledCompanyJob()
        AssignWorker(deps)(world.owner, job.id, world.worker.userId)
        val customer = hub.connect(world.customer)
        val owner = hub.connect(world.owner)
        val here = GeoPoint(31.96, 35.88)

        assertEquals(JobOutcome.Conflict(world.jobs.findById(job.id)!!), hub.shareLocation(world.worker, job.id, here), "not on the way yet")
        world.clock.advanceBy(1.days)
        RecordJobEvent(deps)(world.worker, job.id, FieldEvent(FieldEventType.ON_THE_WAY, world.clock.now(), null))
        customer.drain(); owner.drain()

        assertEquals(JobOutcome.Done(Unit), hub.shareLocation(world.worker, job.id, here))
        assertEquals(JobOutcome.Forbidden, hub.shareLocation(world.customer, job.id, here))
        assertEquals(JobOutcome.NotFound, hub.shareLocation(world.otherCustomer, job.id, here))
        val live = customer.drain().single() as RealtimeEvent.LocationUpdate
        assertEquals(here, live.location)
        assertEquals(job.id, live.jobId)
        assertEquals(emptyList(), owner.drain())
    }
}
