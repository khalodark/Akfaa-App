package com.khalodark.akfaaapp.shared.apicontract.jobs

import kotlinx.serialization.Serializable

/** `POST /jobs/{id}/messages`: [id] is a client UUID and makes resends safe. Kind: TEXT, IMAGE or VOICE. */
@Serializable
data class MessageBody(
    val id: String,
    val kind: String,
    val body: String? = null,
    val blobKey: String? = null,
    val sentAt: String? = null,
)

/** A chat message. Times are ISO-8601 UTC; senderRole is the sender's role on the job. */
@Serializable
data class MessageDto(
    val id: String,
    val jobId: String,
    val senderId: String,
    val senderRole: String,
    val kind: String,
    val body: String? = null,
    val blobKey: String? = null,
    val sentAt: String,
    val receivedAt: String,
)

/** One page of chat, oldest first; pass [nextCursor] as `after` for the next page. */
@Serializable
data class MessagePageResponse(val items: List<MessageDto>, val nextCursor: String? = null)

/** `POST /media`: what is about to be uploaded. Purpose: CHAT_IMAGE or CHAT_VOICE. */
@Serializable
data class MediaSlotBody(val purpose: String, val mime: String, val bytes: Long)

/** A signed upload slot: PUT the bytes to [uploadUrl] with [headers] before [expiresAt], then send [blobKey] in a message. */
@Serializable
data class MediaSlotResponse(
    val blobKey: String,
    val uploadUrl: String,
    val method: String,
    val headers: Map<String, String>,
    val expiresAt: String,
)
