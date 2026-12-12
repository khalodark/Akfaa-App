package com.khalodark.akfaaapp.client.customer.requests

import com.khalodark.akfaaapp.client.core.designsystem.StatusTone
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class RequestRowTest {

    @Test
    fun `every job status has a chip tone`() {
        val tones = JobStatus.entries.associateWith { it.tone() }

        assertEquals(StatusTone.OnTheWay, tones[JobStatus.ON_THE_WAY])
        assertEquals(StatusTone.Pending, tones[JobStatus.REQUESTED])
        assertEquals(StatusTone.Pending, tones[JobStatus.NEGOTIATING])
        assertEquals(StatusTone.Pending, tones[JobStatus.QUOTE_SENT])
        assertEquals(StatusTone.Working, tones[JobStatus.SCHEDULED])
        assertEquals(StatusTone.Working, tones[JobStatus.IN_PROGRESS])
        assertEquals(StatusTone.Finished, tones[JobStatus.PAID])
        assertEquals(StatusTone.Cancelled, tones[JobStatus.CANCELLED_BY_CUSTOMER])
        assertEquals(StatusTone.Cancelled, tones[JobStatus.PROVIDER_NO_SHOW])
        assertEquals(StatusTone.Cancelled, tones[JobStatus.DISPUTED])
    }

    @Test
    fun `an ended job is never shown in a working tone`() {
        JobStatus.entries.filter { it.isTerminal }.forEach { status ->
            assertTrue(status.tone() in setOf(StatusTone.Finished, StatusTone.Cancelled), "$status")
        }
    }

    @Test
    fun `amounts are shown in dinars with three decimals`() {
        assertEquals("45.500", Money(45_500).dinars())
        assertEquals("0.250", Money(250).dinars())
        assertEquals("12.005", Money(12_005).dinars())
    }

    @Test
    fun `the visit time is read in Amman time`() {
        assertEquals(AmmanTime(day = 14, month = 12, time = "12:00"), Instant.parse("2026-12-14T09:00:00Z").inAmman())
        assertEquals(AmmanTime(day = 1, month = 1, time = "01:05"), Instant.parse("2026-12-31T22:05:00Z").inAmman())
    }
}
