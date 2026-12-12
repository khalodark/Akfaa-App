package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.job.JobActor
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/** Job chat and media upload slots (M5): who may write, idempotent sends, paging and media checks. */
class ChatTest {
    private val world = JobWorld()
    private val now get() = world.clock.now()
    private val send = SendMessage(world.chatDeps)
    private val list = ListMessages(world.chatDeps)
    private val slot = RequestUploadSlot(world.chatDeps)

    private suspend fun companyJob(): Job {
        val job = assertIs<JobOutcome.Done<Job>>(
            RequestVisit(world.deps)(world.customer, VisitRequest(world.company.id, world.category, "Abdoun", world.home, null, now + 2.days)),
        ).value
        return job
    }

    private fun text(body: String, id: Uuid = Uuid.generateV7()) = NewMessage(id, MessageKind.TEXT, body = body)

    @Test
    fun `the customer and the provider owner chat and others cannot see the job`() = runTest {
        val job = companyJob()
        val sent = assertIs<JobOutcome.Done<ChatMessage>>(send(world.customer, job.id, text("Is 10am fine?"))).value
        assertEquals(world.customer.userId, sent.senderId)
        assertEquals(JobActor.CUSTOMER, sent.senderRole)
        assertIs<JobOutcome.Done<ChatMessage>>(send(world.owner, job.id, text("Yes")))

        assertEquals(JobOutcome.NotFound, send(world.otherCustomer, job.id, text("hi")))
        assertEquals(JobOutcome.NotFound, send(world.worker, job.id, text("hi")), "not assigned yet")
        assertEquals(JobOutcome.Forbidden, send(world.admin, job.id, text("hi")), "admins read chats but do not write")

        val page = assertIs<JobOutcome.Done<MessagePage>>(list(world.admin, job.id, after = null, limit = 50)).value
        assertEquals(listOf("Is 10am fine?", "Yes"), page.items.map { it.body })
        assertEquals(2, world.chatEvents.messages.size)
    }

    @Test
    fun `a resent message with the same id is stored once`() = runTest {
        val job = companyJob()
        val message = text("On my way?")
        val first = assertIs<JobOutcome.Done<ChatMessage>>(send(world.customer, job.id, message)).value
        world.clock.advanceBy(1.minutes)
        val again = assertIs<JobOutcome.Done<ChatMessage>>(send(world.customer, job.id, message)).value
        assertEquals(first, again)
        assertEquals(1, world.chat.messages.size)
        assertEquals(1, world.chatEvents.messages.size)
        assertEquals(JobOutcome.Rejected(JobRule.MESSAGE_ID_TAKEN), send(world.owner, job.id, message.copy(body = "other")))
    }

    @Test
    fun `text must have a body and media must be the sender's own upload of the right kind`() = runTest {
        val job = companyJob()
        assertEquals(JobOutcome.Rejected(JobRule.MESSAGE_INVALID), send(world.customer, job.id, text("   ")))
        assertEquals(JobOutcome.Rejected(JobRule.MESSAGE_INVALID), send(world.customer, job.id, text("x".repeat(2001))))
        assertEquals(JobOutcome.Rejected(JobRule.MESSAGE_INVALID), send(world.customer, job.id, NewMessage(Uuid.generateV7(), MessageKind.SYSTEM, body = "fake")))

        val photo = assertIs<JobOutcome.Done<UploadSlot>>(slot(world.customer, MediaPurpose.CHAT_IMAGE, "image/jpeg", 200_000)).value
        val image = NewMessage(Uuid.generateV7(), MessageKind.IMAGE, blobKey = photo.blobKey)
        assertEquals(JobOutcome.Rejected(JobRule.MEDIA_INVALID), send(world.owner, job.id, image.copy(id = Uuid.generateV7())), "someone else's upload")
        assertEquals(JobOutcome.Rejected(JobRule.MEDIA_INVALID), send(world.customer, job.id, image.copy(kind = MessageKind.VOICE)))
        assertIs<JobOutcome.Done<ChatMessage>>(send(world.customer, job.id, image))
    }

    @Test
    fun `upload slots enforce type and size limits`() = runTest {
        assertEquals(JobOutcome.Rejected(JobRule.MEDIA_INVALID), slot(world.customer, MediaPurpose.CHAT_IMAGE, "application/pdf", 1_000))
        assertEquals(JobOutcome.Rejected(JobRule.MEDIA_INVALID), slot(world.customer, MediaPurpose.CHAT_IMAGE, "image/png", 10_000_001))
        assertEquals(JobOutcome.Rejected(JobRule.MEDIA_INVALID), slot(world.customer, MediaPurpose.CHAT_VOICE, "audio/mp4", 0))
        val voice = assertIs<JobOutcome.Done<UploadSlot>>(slot(world.customer, MediaPurpose.CHAT_VOICE, "audio/mp4", 900_000)).value
        assertTrue(voice.blobKey.startsWith("chat/${world.customer.userId}/"))
        assertEquals(now + 15.minutes, voice.expiresAt)
        assertEquals(listOf(voice.blobKey), world.blobs.slots)
    }

    @Test
    fun `messages page after a cursor in arrival order`() = runTest {
        val job = companyJob()
        val ids = (1..5).map { n ->
            world.clock.advanceBy(1.minutes)
            assertIs<JobOutcome.Done<ChatMessage>>(send(world.customer, job.id, text("m$n"))).value.id
        }
        val first = assertIs<JobOutcome.Done<MessagePage>>(list(world.customer, job.id, after = null, limit = 2)).value
        assertEquals(listOf("m1", "m2"), first.items.map { it.body })
        assertEquals(ids[1], first.nextCursor)
        val last = assertIs<JobOutcome.Done<MessagePage>>(list(world.owner, job.id, after = ids[3], limit = 2)).value
        assertEquals(listOf("m5"), last.items.map { it.body })
        assertNull(last.nextCursor)
    }

    @Test
    fun `a provider-side message counts as contact for customer not home`() = runTest {
        val job = companyJob()
        send(world.customer, job.id, text("Where are you?"))
        assertEquals(false, world.chat.providerMessagedSince(job.id, now - 1.minutes))
        send(world.owner, job.id, text("Outside your door"))
        assertEquals(true, world.chat.providerMessagedSince(job.id, now - 1.minutes))
        assertEquals(false, world.chat.providerMessagedSince(job.id, now + 1.minutes))
    }
}
