package com.khalodark.akfaaapp.backend.application.settings

import com.khalodark.akfaaapp.shared.domain.job.JobRules
import com.khalodark.akfaaapp.shared.domain.money.BasisPoints
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class PlatformSettingsTest {
    private val seeded = PlatformSettings(
        visitFeeFils = 5_000, commissionBp = 2_000, cancelCutoffMinutes = 120, lateThresholdMinutes = 30,
        notHomeWaitMinutes = 15, commissionDueDays = 3, noShowSuspendCount = 3, noShowSuspendWindowDays = 30,
        searchRadiusMeters = 10_000, arrivalRadiusMeters = 150, proposalTtlMinutes = 1_440,
    )

    @Test
    fun `the seeded settings are exactly the approved job rules`() {
        assertEquals(JobRules(), seeded.jobRules())
    }

    @Test
    fun `admin changes reach the job rules`() {
        val rules = seeded.copy(visitFeeFils = 7_500, commissionBp = 1_500, cancelCutoffMinutes = 180, proposalTtlMinutes = 720).jobRules()!!
        assertEquals(Money(7_500), rules.visitFee)
        assertEquals(BasisPoints(1_500), rules.commissionRate)
        assertEquals(3.hours, rules.cancelCutoff)
        assertEquals(12.hours, rules.proposalLifetime)
        assertEquals(30.minutes, rules.lateThreshold)
        assertEquals(3.days, rules.commissionDue)
    }

    @Test
    fun `without a visit fee there are no job rules, so booking refuses to start`() {
        assertNull(seeded.copy(visitFeeFils = null).jobRules())
    }
}
