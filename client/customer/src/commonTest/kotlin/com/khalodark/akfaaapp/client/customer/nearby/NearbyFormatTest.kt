package com.khalodark.akfaaapp.client.customer.nearby

import kotlin.test.Test
import kotlin.test.assertEquals

class NearbyFormatTest {
    @Test
    fun `distances are kilometres with one decimal in Western digits`() {
        assertEquals("1.2", kilometres(1_200))
        assertEquals("1.3", kilometres(1_250))
        assertEquals("0.1", kilometres(40))
        assertEquals("10.0", kilometres(9_990))
    }

    @Test
    fun `ratings show one decimal`() {
        assertEquals("4.8", rating(4.8))
        assertEquals("4.5", rating(4.4999))
        assertEquals("5.0", rating(5.0))
    }

    @Test
    fun `initials are the first letters of the first two names`() {
        assertEquals("KN", initials("Khaled Nasser"))
        assertEquals("M", initials("mahmoud"))
        assertEquals("خن", initials("خالد ناصر"))
    }
}
