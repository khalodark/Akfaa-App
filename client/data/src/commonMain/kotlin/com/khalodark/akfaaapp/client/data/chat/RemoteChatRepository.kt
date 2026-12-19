package com.khalodark.akfaaapp.client.data.chat

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiProblemException
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessageBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessageDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessagePageResponse
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlin.time.Instant

/** [ChatRepository] over the backend. Messages are not stored on the device yet (OFFLINE_SYNC.md). */
class RemoteChatRepository(private val api: ApiClient) : ChatRepository {

    override suspend fun messages(jobId: String, after: String?): ChatPage = try {
        val page = api.http.get("api/v1/jobs/$jobId/messages") { after?.let { parameter("after", it) } }.body<MessagePageResponse>()
        ChatPage.Loaded(page.items.mapNotNull { it.toMessage() }, page.nextCursor)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ChatPage.Failed
    }

    override suspend fun send(jobId: String, draft: ChatDraft): SendResult = try {
        val stored = api.http.post("api/v1/jobs/$jobId/messages") {
            contentType(ContentType.Application.Json)
            setBody(MessageBody(id = draft.id, kind = MessageKind.TEXT.name, body = draft.text, sentAt = draft.sentAt.toString()))
        }.body<MessageDto>()
        stored.toMessage()?.let { SendResult.Sent(it) } ?: SendResult.Refused
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        if (failure is ApiProblemException && failure.problem.status in CLIENT_ERRORS) SendResult.Refused else SendResult.Offline
    }

    private companion object {
        val CLIENT_ERRORS = 400..499
    }
}

/** Maps a message from the API; a kind this app version does not know gives null. */
fun MessageDto.toMessage(): ChatMessage? {
    val kind = MessageKind.entries.firstOrNull { it.name == kind } ?: return null
    return ChatMessage(id, mine = senderRole == CUSTOMER_ROLE, kind = kind, text = body, sentAt = Instant.parse(sentAt))
}

/** The sender role of the customer on a job (the provider side is PROVIDER_OWNER or PROVIDER_WORKER). */
private const val CUSTOMER_ROLE = "CUSTOMER"
