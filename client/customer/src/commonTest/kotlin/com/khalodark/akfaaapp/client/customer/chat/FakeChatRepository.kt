package com.khalodark.akfaaapp.client.customer.chat

import com.khalodark.akfaaapp.client.data.chat.ChatDraft
import com.khalodark.akfaaapp.client.data.chat.ChatMessage
import com.khalodark.akfaaapp.client.data.chat.ChatPage
import com.khalodark.akfaaapp.client.data.chat.ChatRepository
import com.khalodark.akfaaapp.client.data.chat.MessageKind
import com.khalodark.akfaaapp.client.data.chat.SendResult
import kotlin.time.Instant

/** Answers reads and sends from queues and records each call as text. */
class FakeChatRepository(pages: List<ChatPage> = emptyList(), sends: List<SendResult> = emptyList()) : ChatRepository {
    private val pages = ArrayDeque(pages)
    private val sends = ArrayDeque(sends)
    val calls = mutableListOf<String>()

    override suspend fun messages(jobId: String, after: String?): ChatPage {
        calls += "read $jobId after $after"
        return pages.removeFirst()
    }

    override suspend fun send(jobId: String, draft: ChatDraft): SendResult {
        calls += "send $jobId ${draft.id} ${draft.text}"
        return sends.removeFirst()
    }
}

/** A message at 11:16 Amman time on 14 Dec 2026. */
fun chatMessage(id: String, mine: Boolean = false, text: String = "Hello") =
    ChatMessage(id, mine, MessageKind.TEXT, text, Instant.parse("2026-12-14T08:16:00Z"))
