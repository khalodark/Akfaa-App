package com.khalodark.akfaaapp.shared.domain.geo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GeoPointTest {
    @Test
    fun `distance between two points in Amman is close to the surveyed value`() {
        val abdali = GeoPoint(31.9632, 35.9106)
        val rainbowStreet = GeoPoint(31.9515, 35.9239)
        val metres = abdali.distanceMetresTo(rainbowStreet)
        assertTrue(abs(metres - 1_808.0) < 20.0, "got $metres")
    }

    @Test
    fun `a point is zero metres from itself and coordinates must be valid`() {
        val point = GeoPoint(31.95, 35.91)
        assertTrue(point.distanceMetresTo(point) < 0.001)
        assertFailsWith<IllegalArgumentException> { GeoPoint(91.0, 0.0) }
        assertFailsWith<IllegalArgumentException> { GeoPoint(0.0, 181.0) }
    }
}
