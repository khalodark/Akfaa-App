package com.khalodark.akfaaapp.client.data.chat

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.shared.apicontract.realtime.RealtimeEventDto
import kotlinx.coroutines.flow.Flow

/** What the live channel tells the customer app (API.md, Realtime). */
sealed interface RealtimeEvent {
    /** The channel is (re)connected: anything that changed while it was down must be read again. */
    data object Connected : RealtimeEvent

    /** Job [jobId] changed; its detail should be read again. */
    data class JobChanged(val jobId: String) : RealtimeEvent

    /** A message arrived in the chat of [jobId]. */
    data class NewMessage(val jobId: String, val message: ChatMessage) : RealtimeEvent
}

/** The live channel; collecting [events] keeps it open and reconnects it after a drop. */
fun interface RealtimeChannel {
    fun events(): Flow<RealtimeEvent>
}

/** Reads one server frame; null for frames this app does not use (positions, errors) or cannot read. */
fun parseRealtimeFrame(text: String): RealtimeEvent? {
    val dto = runCatching { ApiClient.ApiJson.decodeFromString(RealtimeEventDto.serializer(), text) }.getOrNull() ?: return null
    return when (dto.type) {
        "ready" -> RealtimeEvent.Connected
        "job.updated" -> dto.job?.let { RealtimeEvent.JobChanged(it.id) }
        "message.new" -> dto.message?.let { message -> message.toMessage()?.let { RealtimeEvent.NewMessage(message.jobId, it) } }
        else -> null
    }
}
