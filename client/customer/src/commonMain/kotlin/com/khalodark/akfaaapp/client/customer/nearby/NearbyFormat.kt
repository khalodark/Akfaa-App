package com.khalodark.akfaaapp.client.customer.nearby

import kotlin.math.roundToInt

/** Metres as kilometres with one decimal ("1.2"), Western digits in every language (owner default). */
internal fun kilometres(metres: Int): String {
    val tenths = (metres / 100.0).roundToInt().coerceAtLeast(1)
    return "${tenths / 10}.${tenths % 10}"
}

/** A star average with one decimal ("4.8"). */
internal fun rating(average: Double): String {
    val tenths = (average * 10).roundToInt()
    return "${tenths / 10}.${tenths % 10}"
}

/** Up to two initials for the avatar circle, from the first two words of the name. */
internal fun initials(name: String): String =
    name.trim().split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }
