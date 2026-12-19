package com.khalodark.akfaaapp.client.data.chat

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.network.SessionStore
import com.khalodark.akfaaapp.client.data.auth.InMemorySecureStore
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class RemoteChatRepositoryTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): RemoteChatRepository {
        val api = ApiClient(ApiConfig("http://backend.test/", "customer"), SessionStore(InMemorySecureStore()), MockEngine { requests += it; handler(it) })
        return RemoteChatRepository(api)
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun message(id: String, role: String, body: String?, kind: String = "TEXT") =
        """{"id":"$id","jobId":"j-1","senderId":"u-$role","senderRole":"$role","kind":"$kind","body":${body?.let { "\"$it\"" }},"sentAt":"2026-12-14T11:16:00Z","receivedAt":"2026-12-14T11:16:01Z"}"""

    @Test
    fun `messages are read oldest first from the cursor and mark which are the customer's`() = runTest {
        val repository = repository {
            json("""{"items":[${message("m-1", "PROVIDER_OWNER", "On my way")},${message("m-2", "CUSTOMER", "Thanks")},${message("m-3", "PROVIDER_OWNER", null, "IMAGE")}],"nextCursor":"c-2"}""")
        }

        val page = repository.messages("j-1", after = "c-1")

        assertEquals("/api/v1/jobs/j-1/messages", requests.single().url.encodedPath)
        assertEquals("c-1", requests.single().url.parameters["after"])
        assertEquals(
            ChatPage.Loaded(
                listOf(
                    ChatMessage("m-1", mine = false, kind = MessageKind.TEXT, text = "On my way", sentAt = Instant.parse("2026-12-14T11:16:00Z")),
                    ChatMessage("m-2", mine = true, kind = MessageKind.TEXT, text = "Thanks", sentAt = Instant.parse("2026-12-14T11:16:00Z")),
                    ChatMessage("m-3", mine = false, kind = MessageKind.IMAGE, text = null, sentAt = Instant.parse("2026-12-14T11:16:00Z")),
                ),
                nextCursor = "c-2",
            ),
            page,
        )
    }

    @Test
    fun `a text message is sent with the client id so a resend is safe`() = runTest {
        val repository = repository { json(message("m-9", "CUSTOMER", "Second floor")) }

        val sent = repository.send("j-1", ChatDraft(id = "m-9", text = "Second floor", sentAt = Instant.parse("2026-12-14T11:18:00Z")))

        assertEquals(SendResult.Sent(ChatMessage("m-9", mine = true, kind = MessageKind.TEXT, text = "Second floor", sentAt = Instant.parse("2026-12-14T11:16:00Z"))), sent)
        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
        assertEquals("m-9", body["id"]!!.jsonPrimitive.content)
        assertEquals("TEXT", body["kind"]!!.jsonPrimitive.content)
        assertEquals("2026-12-14T11:18:00Z", body["sentAt"]!!.jsonPrimitive.content)
    }

    @Test
    fun `failures say whether to try again`() = runTest {
        assertEquals(ChatPage.Failed, repository { throw IOException("offline") }.messages("j-1", null))
        assertEquals(SendResult.Offline, repository { throw IOException("offline") }.send("j-1", ChatDraft("m-9", "Hi", Instant.parse("2026-12-14T11:18:00Z"))))
        assertEquals(
            SendResult.Refused,
            repository { json("""{"type":"about:blank","title":"x","status":422,"code":"chat.message_invalid"}""", HttpStatusCode.UnprocessableEntity) }
                .send("j-1", ChatDraft("m-9", "Hi", Instant.parse("2026-12-14T11:18:00Z"))),
        )
    }
}
