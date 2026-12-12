package com.khalodark.akfaaapp.backend.application.realtime

import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.jobs.ChatEventPublisher
import com.khalodark.akfaaapp.backend.application.jobs.ChatMessage
import com.khalodark.akfaaapp.backend.application.jobs.Job
import com.khalodark.akfaaapp.backend.application.jobs.JobAccess
import com.khalodark.akfaaapp.backend.application.jobs.JobEventPublisher
import com.khalodark.akfaaapp.backend.application.jobs.JobOutcome
import com.khalodark.akfaaapp.backend.application.jobs.JobRepository
import com.khalodark.akfaaapp.backend.application.jobs.ProviderRepository
import com.khalodark.akfaaapp.backend.application.jobs.JobUpdate
import com.khalodark.akfaaapp.backend.application.jobs.isAdmin
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import java.util.concurrent.ConcurrentHashMap
import com.khalodark.akfaaapp.backend.application.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What the realtime channel delivers (API.md: `job.updated`, `message.new`, `location.update`). */
sealed interface RealtimeEvent {
    /** A job changed; sent to the people on the job and to admins. */
    data class JobUpdated(val job: Job) : RealtimeEvent

    /** A new chat message; sent to the people on the job, the sender's other devices included. */
    data class MessageNew(val message: ChatMessage) : RealtimeEvent

    /** The provider's live position while on the way; sent to the job's customer only, never stored. */
    data class LocationUpdate(val jobId: Uuid, val location: GeoPoint, val at: Instant) : RealtimeEvent
}

/** One open connection: the signed-in caller and the events waiting to be written to their socket. */
class RealtimeConnection internal constructor(val principal: Principal) {
    private val queue = Channel<RealtimeEvent>(BUFFER, BufferOverflow.DROP_OLDEST)

    /** Events for this connection, in order. A slow client loses the oldest ones; it reloads on reconnect. */
    val events: ReceiveChannel<RealtimeEvent> get() = queue

    internal fun offer(event: RealtimeEvent) {
        queue.trySend(event)
    }

    internal fun close() {
        queue.close()
    }

    private companion object {
        /** Events kept per connection before the oldest are dropped. */
        const val BUFFER = 64
    }
}

/**
 * Routes job updates, chat messages and live location to the open connections of the people allowed to
 * see them. In memory, so it reaches the clients of this backend instance only; several instances
 * would need a shared bus (not needed for one instance). It takes repositories, not JobDeps, because
 * JobDeps publishes through it.
 */
class RealtimeHub(
    private val jobs: JobRepository,
    private val providers: ProviderRepository,
    private val clock: Clock,
) : JobEventPublisher, ChatEventPublisher {
    private val access = JobAccess(providers)
    private val connections = ConcurrentHashMap<Uuid, MutableSet<RealtimeConnection>>()

    /** Opens a connection for [principal]; call [disconnect] when the socket closes. */
    fun connect(principal: Principal): RealtimeConnection {
        val connection = RealtimeConnection(principal)
        connections.computeIfAbsent(principal.userId) { ConcurrentHashMap.newKeySet() }.add(connection)
        return connection
    }

    /** Closes [connection] and stops delivering to it. */
    fun disconnect(connection: RealtimeConnection) {
        connections[connection.principal.userId]?.remove(connection)
        connection.close()
    }

    override suspend fun publish(update: JobUpdate) {
        val event = RealtimeEvent.JobUpdated(update.job)
        participants(update.job).forEach { deliver(it, event) }
        connections.values.flatten().filter { it.principal.isAdmin() }.forEach { it.offer(event) }
    }

    override suspend fun publish(message: ChatMessage) {
        val job = jobs.findById(message.jobId) ?: return
        participants(job).forEach { deliver(it, RealtimeEvent.MessageNew(message)) }
    }

    /**
     * Forwards the provider's position to the job's customer. Only the provider owner or assigned worker,
     * only while ON_THE_WAY. Nothing is stored or logged (location data is sensitive, SECURITY.md).
     */
    suspend fun shareLocation(principal: Principal, jobId: Uuid, location: GeoPoint): JobOutcome<Unit> {
        val job = jobs.findById(jobId) ?: return JobOutcome.NotFound
        val actor = access.actorFor(principal, job) ?: return JobOutcome.NotFound
        if (actor != JobActor.PROVIDER_OWNER && actor != JobActor.PROVIDER_WORKER) return JobOutcome.Forbidden
        if (job.status != JobStatus.ON_THE_WAY) return JobOutcome.Conflict(job)
        deliver(job.customerId, RealtimeEvent.LocationUpdate(job.id, location, clock.now()))
        return JobOutcome.Done(Unit)
    }

    /** The people on a job: the customer, the provider owner and the assigned worker. */
    private suspend fun participants(job: Job): Set<Uuid> =
        setOfNotNull(job.customerId, job.assignedWorkerId, job.providerId?.let { providers.ownerOf(it) })

    /** Delivers to the user's connections in the app that matches their role on the job. */
    private suspend fun deliver(userId: Uuid, event: RealtimeEvent) {
        connections[userId]?.forEach { connection ->
            if (canSee(connection.principal, event)) connection.offer(event)
        }
    }

    /** Re-checks access per connection, so a customer session never receives a provider-side view and vice versa. */
    private suspend fun canSee(principal: Principal, event: RealtimeEvent): Boolean {
        val job = when (event) {
            is RealtimeEvent.JobUpdated -> event.job
            is RealtimeEvent.MessageNew -> jobs.findById(event.message.jobId)
            is RealtimeEvent.LocationUpdate -> jobs.findById(event.jobId)
        } ?: return false
        return access.actorFor(principal, job) != null
    }
}
