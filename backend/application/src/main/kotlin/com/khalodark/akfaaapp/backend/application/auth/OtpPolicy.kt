package com.khalodark.akfaaapp.backend.application.auth

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The OTP rules. The defaults are SECURITY.md §2. The per-IP and per-device limits have no
 * approved values yet, so they come from configuration.
 */
data class OtpPolicy(
    /** Sends allowed per hashed client IP per hour, across all phones (anti SMS pumping). */
    val maxSendsPerIpPerHour: Int,
    /** Sends allowed per hashed device ID per hour, across all phones. */
    val maxSendsPerDevicePerHour: Int,
    val codeLength: Int = DEFAULT_CODE_LENGTH,
    val codeTtl: Duration = 5.minutes,
    /** Wrong codes allowed on one challenge; the last one locks the phone. */
    val maxAttempts: Int = 5,
    val resendAfter: Duration = 60.seconds,
    val maxSendsPerPhonePerHour: Int = 5,
    val maxSendsPerPhonePerDay: Int = 10,
    /** How long a phone is locked after [maxAttempts] wrong codes. */
    val lockout: Duration = 15.minutes,
) {
    init {
        require(maxSendsPerIpPerHour > 0 && maxSendsPerDevicePerHour > 0) { "OTP send limits must be positive" }
    }

    companion object {
        /** Sign-in codes are six digits (SECURITY.md §2). */
        const val DEFAULT_CODE_LENGTH = 6

        /** Window of the hourly limits. */
        val HOUR: Duration = 1.hours

        /** Window of the daily limit. */
        val DAY: Duration = 24.hours
    }
}
