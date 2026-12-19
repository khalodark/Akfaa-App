package com.khalodark.akfaaapp.client.customer.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.chat.ChatDraft
import com.khalodark.akfaaapp.client.data.chat.ChatMessage
import com.khalodark.akfaaapp.client.data.chat.ChatPage
import com.khalodark.akfaaapp.client.data.chat.ChatRepository
import com.khalodark.akfaaapp.client.data.chat.MessageKind
import com.khalodark.akfaaapp.client.data.chat.RealtimeChannel
import com.khalodark.akfaaapp.client.data.chat.RealtimeEvent
import com.khalodark.akfaaapp.client.data.chat.SendResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** Where a message of the customer's stands. Messages read from the backend are [SENT]. */
enum class LineStatus { SENT, SENDING, NOT_SENT, REFUSED }

/** One row of the chat. */
data class ChatLine(val message: ChatMessage, val status: LineStatus = LineStatus.SENT)

/** The chat under a job: its messages oldest first and the text being typed. */
data class ChatState(
    val lines: List<ChatLine> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    val draft: String = "",
) {
    /** The backend takes at most [MAX_TEXT] characters; the screen warns before the customer sends. */
    val tooLong: Boolean get() = draft.trim().length > MAX_TEXT

    companion object {
        const val MAX_TEXT = 2000
    }
}

/** What the customer does in the chat. */
sealed interface ChatEvent {
    data object Reload : ChatEvent
    data class Type(val text: String) : ChatEvent
    data object Send : ChatEvent

    /** Sends a message that was not delivered again, under the same id. */
    data class Retry(val id: String) : ChatEvent
}

/**
 * The chat of the job shown: reads it all, adds messages arriving on the live channel, and reads what
 * came after the last one whenever the channel reconnects. Messages are not kept on the device yet.
 */
class ChatViewModel(
    private val chat: ChatRepository,
    private val realtime: RealtimeChannel,
    private val clock: Clock,
    private val newId: () -> String = { Uuid.random().toString() },
) : ViewModel() {
    private val state = MutableStateFlow(ChatState())
    private var jobId: String? = null
    private var listening: Job? = null

    val uiState: StateFlow<ChatState> = state.asStateFlow()

    /** Shows the chat of [id], unless it is already shown. */
    fun show(id: String) {
        if (id == jobId) return
        leave()
        jobId = id
        state.value = ChatState(loading = true)
        readAfterLast(id)
        listening = viewModelScope.launch {
            realtime.events().collect { event ->
                when (event) {
                    RealtimeEvent.Connected -> readAfterLast(id)
                    is RealtimeEvent.NewMessage -> if (event.jobId == id) add(listOf(event.message))
                    is RealtimeEvent.JobChanged -> Unit
                }
            }
        }
    }

    /** The job closed: stop listening and forget its chat. */
    fun leave() {
        listening?.cancel()
        listening = null
        jobId = null
        state.value = ChatState()
    }

    /** Handles one user action. */
    fun onEvent(event: ChatEvent) {
        val id = jobId ?: return
        when (event) {
            ChatEvent.Reload -> {
                state.update { it.copy(loading = true, failed = false) }
                readAfterLast(id)
            }
            is ChatEvent.Type -> state.update { it.copy(draft = event.text) }
            ChatEvent.Send -> {
                val text = state.value.draft.trim()
                if (text.isEmpty() || state.value.tooLong) return
                val draft = ChatDraft(newId(), text, clock.now())
                state.update { it.copy(draft = "", lines = it.lines + ChatLine(draft.toMessage(), LineStatus.SENDING)) }
                send(id, draft)
            }
            is ChatEvent.Retry -> {
                val line = state.value.lines.firstOrNull { it.message.id == event.id && it.status == LineStatus.NOT_SENT } ?: return
                setStatus(event.id, LineStatus.SENDING)
                send(id, ChatDraft(line.message.id, line.message.text.orEmpty(), line.message.sentAt))
            }
        }
    }

    /** Reads every page after the last message the backend has confirmed. */
    private fun readAfterLast(id: String) {
        viewModelScope.launch {
            var after = state.value.lines.lastOrNull { it.status == LineStatus.SENT }?.message?.id
            while (true) {
                when (val page = chat.messages(id, after)) {
                    ChatPage.Failed -> {
                        state.update { it.copy(loading = false, failed = true) }
                        return@launch
                    }
                    is ChatPage.Loaded -> {
                        add(page.messages)
                        after = page.nextCursor ?: break
                    }
                }
            }
            state.update { it.copy(loading = false, failed = false) }
        }
    }

    private fun send(id: String, draft: ChatDraft) {
        viewModelScope.launch {
            when (val result = chat.send(id, draft)) {
                is SendResult.Sent -> add(listOf(result.message))
                SendResult.Offline -> setStatus(draft.id, LineStatus.NOT_SENT)
                SendResult.Refused -> setStatus(draft.id, LineStatus.REFUSED)
            }
        }
    }

    /** Adds stored messages; one already shown (a resend, or our own echoed live) replaces its row. */
    private fun add(messages: List<ChatMessage>) = state.update { current ->
        messages.fold(current.lines) { lines, message ->
            val at = lines.indexOfFirst { it.message.id == message.id }
            if (at < 0) lines + ChatLine(message) else lines.toMutableList().apply { set(at, ChatLine(message)) }
        }.let { current.copy(lines = it) }
    }

    private fun setStatus(messageId: String, status: LineStatus) = state.update { current ->
        current.copy(lines = current.lines.map { if (it.message.id == messageId) it.copy(status = status) else it })
    }

    private fun ChatDraft.toMessage() = ChatMessage(id, mine = true, kind = MessageKind.TEXT, text = text, sentAt = sentAt)
}
