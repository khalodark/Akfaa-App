package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.jobs.ChatMessage
import com.khalodark.akfaaapp.backend.application.jobs.ChatRepository
import com.khalodark.akfaaapp.backend.application.jobs.MediaObject
import com.khalodark.akfaaapp.backend.application.jobs.MediaPurpose
import com.khalodark.akfaaapp.backend.application.jobs.MediaRepository
import com.khalodark.akfaaapp.backend.application.jobs.MessageKind
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid

/** Exposed mapping of `chat_messages` (V011). */
internal object ChatMessagesTable : Table("chat_messages") {
    val id = uuid("id")
    val jobId = uuid("job_id")
    val senderId = uuid("sender_id")
    val senderRole = text("sender_role")
    val kind = text("kind")
    val body = text("body").nullable()
    val blobKey = text("blob_key").nullable()
    val sentAt = timestampWithTimeZone("sent_at")
    val receivedAt = timestampWithTimeZone("received_at")
    override val primaryKey = PrimaryKey(id)
}

/** Exposed mapping of `media_objects` (V011). */
internal object MediaObjectsTable : Table("media_objects") {
    val blobKey = text("blob_key")
    val ownerUserId = uuid("owner_user_id")
    val purpose = text("purpose")
    val mime = text("mime")
    val bytes = long("bytes")
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(blobKey)
}

/** Job chat in PostgreSQL; pages by (received_at, id), which the index covers. */
class ExposedChatRepository(private val database: Database) : ChatRepository {

    override suspend fun add(message: ChatMessage): Boolean = suspendTransaction(db = database) {
        ChatMessagesTable.insertIgnore {
            it[id] = message.id
            it[jobId] = message.jobId
            it[senderId] = message.senderId
            it[senderRole] = message.senderRole.name
            it[kind] = message.kind.name
            it[body] = message.body
            it[blobKey] = message.blobKey
            it[sentAt] = message.sentAt.toOffsetDateTime()
            it[receivedAt] = message.receivedAt.toOffsetDateTime()
        }.insertedCount > 0
    }

    override suspend fun find(id: Uuid): ChatMessage? = suspendTransaction(db = database) {
        ChatMessagesTable.selectAll().where { ChatMessagesTable.id eq id }.singleOrNull()?.toMessage()
    }

    override suspend fun list(jobId: Uuid, after: Uuid?, limit: Int): List<ChatMessage> = suspendTransaction(db = database) {
        val cursor = after?.let { ChatMessagesTable.selectAll().where { ChatMessagesTable.id eq it }.singleOrNull() }
        ChatMessagesTable.selectAll().where {
            val onJob = ChatMessagesTable.jobId eq jobId
            if (cursor == null) {
                onJob
            } else {
                val at = cursor[ChatMessagesTable.receivedAt]
                onJob and ((ChatMessagesTable.receivedAt greater at) or ((ChatMessagesTable.receivedAt eq at) and (ChatMessagesTable.id greater cursor[ChatMessagesTable.id])))
            }
        }.orderBy(ChatMessagesTable.receivedAt to SortOrder.ASC, ChatMessagesTable.id to SortOrder.ASC)
            .limit(limit).map { it.toMessage() }
    }

    override suspend fun providerMessagedSince(jobId: Uuid, since: Instant): Boolean = suspendTransaction(db = database) {
        ChatMessagesTable.selectAll().where {
            (ChatMessagesTable.jobId eq jobId) and
                (ChatMessagesTable.receivedAt greaterEq since.toOffsetDateTime()) and
                (ChatMessagesTable.kind neq MessageKind.SYSTEM.name) and
                (ChatMessagesTable.senderRole inList listOf(JobActor.PROVIDER_OWNER.name, JobActor.PROVIDER_WORKER.name))
        }.limit(1).any()
    }

    private fun ResultRow.toMessage() = ChatMessage(
        id = this[ChatMessagesTable.id],
        jobId = this[ChatMessagesTable.jobId],
        senderId = this[ChatMessagesTable.senderId],
        senderRole = JobActor.valueOf(this[ChatMessagesTable.senderRole]),
        kind = MessageKind.valueOf(this[ChatMessagesTable.kind]),
        body = this[ChatMessagesTable.body],
        blobKey = this[ChatMessagesTable.blobKey],
        sentAt = this[ChatMessagesTable.sentAt].toInstant().toKotlinInstant(),
        receivedAt = this[ChatMessagesTable.receivedAt].toInstant().toKotlinInstant(),
    )
}

/** Uploaded media records in PostgreSQL. */
class ExposedMediaRepository(private val database: Database) : MediaRepository {

    override suspend fun add(media: MediaObject) {
        suspendTransaction(db = database) {
            MediaObjectsTable.insert {
                it[blobKey] = media.blobKey
                it[ownerUserId] = media.ownerUserId
                it[purpose] = media.purpose.name
                it[mime] = media.mime
                it[bytes] = media.bytes
                it[createdAt] = media.createdAt.toOffsetDateTime()
            }
        }
    }

    override suspend fun find(blobKey: String): MediaObject? = suspendTransaction(db = database) {
        MediaObjectsTable.selectAll().where { MediaObjectsTable.blobKey eq blobKey }.singleOrNull()?.let {
            MediaObject(
                it[MediaObjectsTable.blobKey], it[MediaObjectsTable.ownerUserId], MediaPurpose.valueOf(it[MediaObjectsTable.purpose]),
                it[MediaObjectsTable.mime], it[MediaObjectsTable.bytes], it[MediaObjectsTable.createdAt].toInstant().toKotlinInstant(),
            )
        }
    }
}

private fun Instant.toOffsetDateTime(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)
