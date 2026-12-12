package com.khalodark.akfaaapp.shared.domain.geo

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A WGS 84 position. Sensitive data: never log it (SECURITY.md). */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0) { "latitude out of range" }
        require(longitude in -180.0..180.0) { "longitude out of range" }
    }

    /** Great-circle (haversine) distance; accurate to well under a metre at city scale. */
    fun distanceMetresTo(other: GeoPoint): Double {
        val dLat = (other.latitude - latitude).toRadians()
        val dLon = (other.longitude - longitude).toRadians()
        val a = sin(dLat / 2).let { it * it } +
            cos(latitude.toRadians()) * cos(other.latitude.toRadians()) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS_METRES * asin(sqrt(a))
    }

    override fun toString() = "GeoPoint(…)"

    private companion object {
        /** Mean Earth radius (IUGG). */
        const val EARTH_RADIUS_METRES = 6_371_008.8

        fun Double.toRadians() = this * kotlin.math.PI / 180.0
    }
}
