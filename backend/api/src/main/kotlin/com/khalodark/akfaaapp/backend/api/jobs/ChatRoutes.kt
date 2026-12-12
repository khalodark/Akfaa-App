package com.khalodark.akfaaapp.backend.api.jobs

import com.khalodark.akfaaapp.backend.api.auth.ACCESS_TOKEN_AUTH
import com.khalodark.akfaaapp.backend.api.auth.requirePrincipal
import com.khalodark.akfaaapp.backend.api.http.ProblemCode
import com.khalodark.akfaaapp.backend.api.http.ProblemException
import com.khalodark.akfaaapp.backend.application.jobs.ChatDeps
import com.khalodark.akfaaapp.backend.application.jobs.ChatMessage
import com.khalodark.akfaaapp.backend.application.jobs.ListMessages
import com.khalodark.akfaaapp.backend.application.jobs.MediaPurpose
import com.khalodark.akfaaapp.backend.application.jobs.MessageKind
import com.khalodark.akfaaapp.backend.application.jobs.NewMessage
import com.khalodark.akfaaapp.backend.application.jobs.RequestUploadSlot
import com.khalodark.akfaaapp.backend.application.jobs.SendMessage
import com.khalodark.akfaaapp.shared.apicontract.jobs.MediaSlotBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.MediaSlotResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessageBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessageDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.MessagePageResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

private const val DEFAULT_MESSAGES = 50
private const val MAX_MESSAGES = 100

/** The chat use cases behind the chat and media routes. */
data class ChatEndpoints(val send: SendMessage, val list: ListMessages, val uploadSlot: RequestUploadSlot) {
    companion object {
        /** Builds every chat endpoint over one set of chat ports. */
        fun create(deps: ChatDeps) = ChatEndpoints(SendMessage(deps), ListMessages(deps), RequestUploadSlot(deps))
    }
}

/**
 * `GET/POST /api/v1/jobs/{id}/messages` and `POST /api/v1/media` (API.md §2, Chat and media).
 * Sends are idempotent by the client's message ID, so they need no Idempotency-Key.
 */
fun Route.chatRoutes(endpoints: ChatEndpoints) {
    route("/api/v1") {
        authenticate(ACCESS_TOKEN_AUTH) {
            get("/jobs/{id}/messages") {
                val params = call.request.queryParameters
                val after = params["after"]?.uuidField("after")
                val limit = params["limit"]?.let { it.toIntOrNull()?.takeIf { n -> n in 1..MAX_MESSAGES } ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "limit must be 1 to $MAX_MESSAGES") }
                    ?: DEFAULT_MESSAGES
                val page = endpoints.list(call.requirePrincipal(), pathId("id"), after, limit).orThrow()
                call.respond(MessagePageResponse(page.items.map { it.toDto() }, page.nextCursor?.toString()))
            }
            post("/jobs/{id}/messages") {
                val jobId = pathId("id")
                val body = call.receive<MessageBody>()
                val message = NewMessage(
                    id = body.id.uuidField("id"),
                    kind = body.kind.enumField<MessageKind>("kind"),
                    body = body.body,
                    blobKey = body.blobKey,
                    sentAt = body.sentAt?.instantField("sentAt"),
                )
                call.respond(endpoints.send(call.requirePrincipal(), jobId, message).orThrow().toDto())
            }
            post("/media") {
                val body = call.receive<MediaSlotBody>()
                val slot = endpoints.uploadSlot(call.requirePrincipal(), body.purpose.enumField<MediaPurpose>("purpose"), body.mime, body.bytes).orThrow()
                call.respond(HttpStatusCode.Created, MediaSlotResponse(slot.blobKey, slot.uploadUrl, "PUT", slot.headers, slot.expiresAt.toString()))
            }
        }
    }
}

/** The wire form of a chat message. */
internal fun ChatMessage.toDto() = MessageDto(
    id.toString(), jobId.toString(), senderId.toString(), senderRole.name, kind.name, body, blobKey, sentAt.toString(), receivedAt.toString(),
)
