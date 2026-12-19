package com.khalodark.akfaaapp.client.data.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class RealtimeEventTest {
    private val job = """{"id":"j-1","code":"AK-1","status":"SCHEDULED","customerId":"u-1","categoryId":"c-1","discount":{"fils":0},"owedFee":{"fils":0},"version":3}"""

    @Test
    fun `ready means connected so missed changes must be read again`() {
        assertEquals(RealtimeEvent.Connected, parseRealtimeFrame("""{"type":"ready"}"""))
    }

    @Test
    fun `a changed job names the job`() {
        val event = parseRealtimeFrame("""{"type":"job.updated","job":$job}""")

        assertEquals(RealtimeEvent.JobChanged("j-1"), event)
    }

    @Test
    fun `a new message carries the message for its job`() {
        val event = parseRealtimeFrame(
            """{"type":"message.new","message":{"id":"m-1","jobId":"j-1","senderId":"u-2","senderRole":"PROVIDER_OWNER","kind":"TEXT","body":"Hi","sentAt":"2026-12-14T11:16:00Z","receivedAt":"2026-12-14T11:16:01Z"}}""",
        )

        assertEquals(
            RealtimeEvent.NewMessage("j-1", ChatMessage("m-1", mine = false, kind = MessageKind.TEXT, text = "Hi", sentAt = Instant.parse("2026-12-14T11:16:00Z"))),
            event,
        )
    }

    @Test
    fun `frames the customer app does not use or cannot read are skipped`() {
        assertNull(parseRealtimeFrame("""{"type":"location.update","jobId":"j-1","location":{"lat":31.9,"lng":35.9},"at":"2026-12-14T11:16:00Z"}"""))
        assertNull(parseRealtimeFrame("""{"type":"error","code":"request.malformed"}"""))
        assertNull(parseRealtimeFrame("""{"type":"job.updated"}"""))
        assertNull(parseRealtimeFrame("not json"))
    }
}
