package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.notifications.Notification
import com.khalodark.akfaaapp.backend.application.notifications.Notifier
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A chat message kind (DATABASE.md `chat_messages`). SYSTEM messages come from the server only. */
enum class MessageKind { TEXT, IMAGE, VOICE, SYSTEM }

/** A stored chat message. [id] is the client's UUID and doubles as its idempotency key. */
data class ChatMessage(
    val id: Uuid,
    val jobId: Uuid,
    val senderId: Uuid,
    val senderRole: JobActor,
    val kind: MessageKind,
    val body: String?,
    val blobKey: String?,
    val sentAt: Instant,
    val receivedAt: Instant,
)

/** What a client sends; [sentAt] is the device time, defaulting to the server time. */
data class NewMessage(val id: Uuid, val kind: MessageKind, val body: String? = null, val blobKey: String? = null, val sentAt: Instant? = null)

/** One page of a job's chat, oldest first; [nextCursor] is the last message's ID when more may follow. */
data class MessagePage(val items: List<ChatMessage>, val nextCursor: Uuid?)

/** What an upload is for; each purpose has its own types and size limit (SECURITY.md: media uploads). */
enum class MediaPurpose(val kind: MessageKind, val mimeTypes: Set<String>, val maxBytes: Long) {
    CHAT_IMAGE(MessageKind.IMAGE, setOf("image/jpeg", "image/png", "image/webp", "image/heic"), 10_000_000),

    /** Voice notes are capped at 2 minutes in the app; 5 MB covers 2 minutes of AAC with room to spare. */
    CHAT_VOICE(MessageKind.VOICE, setOf("audio/mp4", "audio/aac", "audio/mpeg", "audio/ogg"), 5_000_000),
}

/** A media object row: who uploaded what, for which purpose. */
data class MediaObject(val blobKey: String, val ownerUserId: Uuid, val purpose: MediaPurpose, val mime: String, val bytes: Long, val createdAt: Instant)

/** Where and until when the client may upload; [headers] must be sent with the upload. */
data class UploadSlot(val blobKey: String, val uploadUrl: String, val headers: Map<String, String>, val expiresAt: Instant)

/** Port: job chat storage (`chat_messages`). Also tells the visit rules whether the provider side wrote. */
interface ChatRepository : JobMessages {
    /** Stores [message]; false when a message with its ID already exists. */
    suspend fun add(message: ChatMessage): Boolean

    /** The message with [id], on any job. */
    suspend fun find(id: Uuid): ChatMessage?

    /** The job's messages in arrival order, after the message [after] (exclusive). */
    suspend fun list(jobId: Uuid, after: Uuid?, limit: Int): List<ChatMessage>
}

/** Port: uploaded media records (`media_objects`). */
interface MediaRepository {
    /** Records a planned upload. */
    suspend fun add(media: MediaObject)

    /** The media object with [blobKey]. */
    suspend fun find(blobKey: String): MediaObject?
}

/** Port: object storage behind signed URLs. Not chosen yet: a fake stands in. */
fun interface BlobStorage {
    /** A signed URL the client may PUT [bytes] of [mime] to, until [expiresAt]. */
    suspend fun uploadSlot(blobKey: String, mime: String, bytes: Long, expiresAt: Instant): UploadSlot
}

/** Port: realtime delivery of new chat messages. Called after the message is stored. */
fun interface ChatEventPublisher {
    /** Publishes [message]; must not throw for delivery problems. */
    suspend fun publish(message: ChatMessage)
}

/** What the chat use cases need besides the job ports. */
class ChatDeps(
    val jobs: JobDeps,
    val messages: ChatRepository,
    val media: MediaRepository,
    val blobs: BlobStorage,
    val events: ChatEventPublisher,
    val notifier: Notifier,
)

/** Loads a job the caller may see, with their role; null means 404. */
private suspend fun ChatDeps.visibleJob(principal: Principal, jobId: Uuid): Pair<Job, JobActor>? {
    val job = jobs.jobs.findById(jobId) ?: return null
    val actor = jobs.access.actorFor(principal, job) ?: return null
    return job to actor
}

/** Sends a chat message on a job: customer, provider owner or assigned worker. Admins read only. */
class SendMessage(private val deps: ChatDeps) {

    suspend operator fun invoke(principal: Principal, jobId: Uuid, message: NewMessage): JobOutcome<ChatMessage> {
        val (job, actor) = deps.visibleJob(principal, jobId) ?: return JobOutcome.NotFound
        if (actor == JobActor.ADMIN) return JobOutcome.Forbidden
        deps.messages.find(message.id)?.let { existing ->
            val replay = existing.jobId == jobId && existing.senderId == principal.userId
            return if (replay) JobOutcome.Done(existing) else JobOutcome.Rejected(JobRule.MESSAGE_ID_TAKEN)
        }
        validate(principal, message)?.let { return JobOutcome.Rejected(it) }

        val now = deps.jobs.clock.now()
        val stored = ChatMessage(
            id = message.id, jobId = jobId, senderId = principal.userId, senderRole = actor, kind = message.kind,
            body = message.body?.trim()?.takeIf { it.isNotEmpty() }, blobKey = message.blobKey,
            sentAt = message.sentAt?.takeIf { it <= now } ?: now, receivedAt = now,
        )
        if (!deps.messages.add(stored)) return deps.messages.find(message.id)?.let { JobOutcome.Done(it) } ?: JobOutcome.Rejected(JobRule.MESSAGE_ID_TAKEN)
        deps.events.publish(stored)
        recipients(job, principal.userId).forEach { userId ->
            deps.notifier.notify(Notification(userId, "message_new", "message_new:${stored.id}", mapOf("jobId" to job.id.toString(), "code" to job.publicCode)), now)
        }
        return JobOutcome.Done(stored)
    }

    private suspend fun validate(principal: Principal, message: NewMessage): JobRule? = when (message.kind) {
        MessageKind.SYSTEM -> JobRule.MESSAGE_INVALID
        MessageKind.TEXT -> {
            val body = message.body?.trim().orEmpty()
            if (body.isEmpty() || body.length > MAX_TEXT || message.blobKey != null) JobRule.MESSAGE_INVALID else null
        }
        MessageKind.IMAGE, MessageKind.VOICE -> {
            val media = message.blobKey?.let { deps.media.find(it) }
            when {
                media == null || media.ownerUserId != principal.userId || media.purpose.kind != message.kind -> JobRule.MEDIA_INVALID
                (message.body?.length ?: 0) > MAX_TEXT -> JobRule.MESSAGE_INVALID
                else -> null
            }
        }
    }

    /** The other people on the job: the customer and the provider's person on it (worker, else owner). */
    private suspend fun recipients(job: Job, sender: Uuid): List<Uuid> {
        val providerSide = job.assignedWorkerId ?: job.providerId?.let { deps.jobs.providers.ownerOf(it) }
        return listOfNotNull(job.customerId, providerSide).distinct().filter { it != sender }
    }

    private companion object {
        /** Longest text message, in characters. */
        const val MAX_TEXT = 2000
    }
}

/** Reads a job's chat; admins may read every job's chat (REQUIREMENTS.md: disputes). */
class ListMessages(private val deps: ChatDeps) {
    suspend operator fun invoke(principal: Principal, jobId: Uuid, after: Uuid?, limit: Int): JobOutcome<MessagePage> {
        deps.visibleJob(principal, jobId) ?: return JobOutcome.NotFound
        val rows = deps.messages.list(jobId, after, limit + 1)
        val items = rows.take(limit)
        return JobOutcome.Done(MessagePage(items, items.lastOrNull()?.id.takeIf { rows.size > limit }))
    }
}

/** Hands out a signed upload slot after checking the media type and size for [MediaPurpose]. */
class RequestUploadSlot(private val deps: ChatDeps) {
    suspend operator fun invoke(principal: Principal, purpose: MediaPurpose, mime: String, bytes: Long): JobOutcome<UploadSlot> {
        if (mime !in purpose.mimeTypes || bytes <= 0 || bytes > purpose.maxBytes) return JobOutcome.Rejected(JobRule.MEDIA_INVALID)
        val now = deps.jobs.clock.now()
        val blobKey = "chat/${principal.userId}/${Uuid.generateV7()}"
        deps.media.add(MediaObject(blobKey, principal.userId, purpose, mime, bytes, now))
        return JobOutcome.Done(deps.blobs.uploadSlot(blobKey, mime, bytes, now + SLOT_LIFETIME))
    }

    private companion object {
        /** How long a signed upload URL stays valid. */
        val SLOT_LIFETIME = 15.minutes
    }
}
