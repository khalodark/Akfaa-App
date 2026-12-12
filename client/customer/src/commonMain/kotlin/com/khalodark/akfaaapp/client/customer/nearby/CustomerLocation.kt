package com.khalodark.akfaaapp.client.customer.nearby

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint

/**
 * Where to search for technicians: the job address. Sensitive data, never logged. Saved addresses and
 * the device location come later; null means no place is known yet.
 */
fun interface CustomerLocation {
    suspend fun current(): GeoPoint?
}

/**
 * Temporary source until addresses and location permission are built: a fixed point in central Amman,
 * so discovery can be tried end to end. To be replaced, not shipped.
 */
class FixedCustomerLocation(private val point: GeoPoint = AMMAN_CENTRE) : CustomerLocation {
    override suspend fun current() = point

    private companion object {
        val AMMAN_CENTRE = GeoPoint(31.9539, 35.9106)
    }
}
