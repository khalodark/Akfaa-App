package com.khalodark.akfaaapp.backend.infrastructure.auth

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.khalodark.akfaaapp.backend.application.auth.DevOtpInbox
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.test.runTest
import org.slf4j.LoggerFactory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DevOtpSenderTest {

    private val logger = LoggerFactory.getLogger(DevOtpSender::class.java) as Logger
    private val appender = ListAppender<ILoggingEvent>().apply { start() }.also { logger.addAppender(it) }
    private val inbox = DevOtpInbox()
    private val sender = DevOtpSender(inbox)
    private val phone = PhoneNumber.fromE164("+962791234567")!!

    @AfterTest
    fun detach() {
        logger.detachAppender(appender)
    }

    @Test
    fun `the code goes to the development inbox and the newest one wins`() = runTest {
        sender.send(phone, "111111")
        sender.send(phone, "482913")

        assertEquals("482913", inbox.latest(phone))
        assertNull(inbox.latest(PhoneNumber.fromE164("+962781234567")!!))
    }

    @Test
    fun `the log says a code was sent but never shows the code or the full number`() = runTest {
        sender.send(phone, "482913")

        val messages = appender.list.map { it.formattedMessage }
        assertEquals(1, messages.size)
        assertTrue("+962 7X XXX XX67" in messages.single())
        assertFalse(messages.any { "482913" in it }, "the OTP must never be logged")
        assertFalse(messages.any { "791234567" in it }, "the full phone must never be logged")
    }
}
