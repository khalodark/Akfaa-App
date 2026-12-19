package com.khalodark.akfaaapp.client.data.chat

import kotlin.time.Instant

/** What a message carries. Photos and voice notes need object storage, which is not chosen yet. */
enum class MessageKind { TEXT, IMAGE, VOICE }

/** One chat message on a job; [mine] is true for the customer's own messages. */
data class ChatMessage(val id: String, val mine: Boolean, val kind: MessageKind, val text: String?, val sentAt: Instant)

/** A message being sent. [id] is a client UUID: resending it never makes a second message. */
data class ChatDraft(val id: String, val text: String, val sentAt: Instant)

/** One page of a job's chat, oldest first; pass [nextCursor] to read what came after. */
sealed interface ChatPage {
    data class Loaded(val messages: List<ChatMessage>, val nextCursor: String?) : ChatPage
    data object Failed : ChatPage
}

/** The answer to sending a message. */
sealed interface SendResult {
    data class Sent(val message: ChatMessage) : SendResult

    /** Not delivered; the same draft can be sent again. */
    data object Offline : SendResult

    /** The backend refused it (too long, chat closed, …); sending again will not help. */
    data object Refused : SendResult
}

/** The chat of one job (API.md, Chat and media). */
interface ChatRepository {
    suspend fun messages(jobId: String, after: String?): ChatPage

    suspend fun send(jobId: String, draft: ChatDraft): SendResult
}
