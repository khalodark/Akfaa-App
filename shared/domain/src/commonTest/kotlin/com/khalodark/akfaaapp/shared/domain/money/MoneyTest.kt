package com.khalodark.akfaaapp.shared.domain.money

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MoneyTest {
    @Test
    fun `money is counted in fils and adds and subtracts exactly`() {
        assertEquals(Money(25_000), Money.jod(25))
        assertEquals(Money(7_500), Money(5_000) + Money(2_500))
        assertEquals(Money(-2_500), Money(2_500) - Money(5_000))
        assertEquals(Money(-1), -Money(1))
    }

    @Test
    fun `commission is the rate of the amount rounded half up to the nearest fils`() {
        val twentyPercent = BasisPoints(2_000)
        assertEquals(Money(5_000), Money(25_000).share(twentyPercent))
        assertEquals(Money(1), Money(3).share(twentyPercent)) // 0.6 fils rounds up
        assertEquals(Money(0), Money(2).share(twentyPercent)) // 0.4 fils rounds down
        assertEquals(Money(1), Money(5).share(BasisPoints(1_000))) // exactly 0.5 rounds up
        assertEquals(Money(-1), Money(-5).share(BasisPoints(1_000))) // symmetric for credits
        assertEquals(Money(2_500), Money(5_000).share(BasisPoints.HALF))
    }

    @Test
    fun `a rate is between 0 and 100 percent`() {
        assertFailsWith<IllegalArgumentException> { BasisPoints(-1) }
        assertFailsWith<IllegalArgumentException> { BasisPoints(10_001) }
        assertEquals(Money(5_000), Money(5_000).share(BasisPoints.FULL))
    }
}
