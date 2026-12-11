package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.jobs.ChatMessage
import com.khalodark.akfaaapp.backend.application.jobs.MediaObject
import com.khalodark.akfaaapp.backend.application.jobs.MediaPurpose
import com.khalodark.akfaaapp.backend.application.jobs.MessageKind
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Chat messages and media objects against a scratch PostgreSQL database (V011). */
class ExposedChatRepositoriesTest {
    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val exposed = Databases.connect(database.dataSource)
    private val chat = ExposedChatRepository(exposed)
    private val media = ExposedMediaRepository(exposed)

    private val customer = Uuid.parse("00000000-0000-7000-8000-0000000000a1")
    private val owner = Uuid.parse("00000000-0000-7000-8000-0000000000a2")
    private val provider = Uuid.parse("00000000-0000-7000-8000-0000000000b1")
    private val category = Uuid.parse("00000000-0000-7000-8000-0000000000c1")
    private val job = Uuid.parse("00000000-0000-7000-8000-0000000000d1")
    private val now = Instant.parse("2026-12-20T07:00:00Z")

    init {
        execute("INSERT INTO users (id, phone_e164) VALUES ('$customer', '+962790000011'), ('$owner', '+962790000012')")
        execute("INSERT INTO service_categories (id, name_ar, name_en, icon_key) VALUES ('$category', 'سباكة', 'Plumbing', 'plumbing')")
        execute("INSERT INTO providers (id, type, display_name, status) VALUES ('$provider', 'COMPANY', 'Fix Co', 'ACTIVE')")
        execute("INSERT INTO jobs (id, public_code, customer_id, provider_id, category_id, status) VALUES ('$job', 'AK-1', '$customer', '$provider', '$category', 'REQUESTED')")
    }

    @AfterTest
    fun dropDatabase() = database.close()

    private fun execute(sql: String) = database.dataSource.connection.use { connection ->
        connection.autoCommit = true
        connection.createStatement().use { it.execute(sql) }
    }

    private fun message(sender: Uuid, role: JobActor, at: Instant, body: String = "hi", kind: MessageKind = MessageKind.TEXT, blobKey: String? = null) =
        ChatMessage(Uuid.generateV7(), job, sender, role, kind, body, blobKey, at - 1.minutes, at)

    @Test
    fun `a message is stored once by its id and read back whole`() = runTest {
        val first = message(customer, JobActor.CUSTOMER, now, body = "مرحبا")
        assertTrue(chat.add(first))
        assertFalse(chat.add(first.copy(body = "changed")))
        assertEquals(first, chat.find(first.id))
        assertNull(chat.find(Uuid.generateV7()))
    }

    @Test
    fun `messages page in arrival order after a cursor`() = runTest {
        val all = (1..4).map { n -> message(customer, JobActor.CUSTOMER, now + n.minutes, body = "m$n").also { chat.add(it) } }
        assertEquals(listOf("m1", "m2"), chat.list(job, null, 2).map { it.body })
        assertEquals(listOf("m3", "m4"), chat.list(job, all[1].id, 10).map { it.body })
        assertEquals(emptyList(), chat.list(job, all[3].id, 10))
    }

    @Test
    fun `only provider-side messages count as contact`() = runTest {
        chat.add(message(customer, JobActor.CUSTOMER, now))
        assertFalse(chat.providerMessagedSince(job, now - 5.minutes))
        chat.add(message(owner, JobActor.PROVIDER_OWNER, now))
        assertTrue(chat.providerMessagedSince(job, now - 5.minutes))
        assertFalse(chat.providerMessagedSince(job, now + 1.minutes))
    }

    @Test
    fun `media objects round-trip and image messages keep their blob key`() = runTest {
        val photo = MediaObject("chat/$customer/p1", customer, MediaPurpose.CHAT_IMAGE, "image/jpeg", 120_000, now)
        media.add(photo)
        assertEquals(photo, media.find(photo.blobKey))
        assertNull(media.find("chat/none"))
        val image = message(customer, JobActor.CUSTOMER, now, kind = MessageKind.IMAGE, blobKey = photo.blobKey).copy(body = null)
        chat.add(image)
        assertEquals(image, chat.find(image.id))
    }
}
