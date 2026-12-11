package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** One code sent to [phone]. Only [codeHash] is kept, never the code (`otp_challenges`, V001). */
data class OtpChallenge(
    val id: Uuid,
    val phone: PhoneNumber,
    val codeHash: String,
    val createdAt: Instant,
    val expiresAt: Instant,
    val attempts: Int = 0,
    val lastAttemptAt: Instant? = null,
    val consumedAt: Instant? = null,
    /** Hashed client IP and device ID, for the per-origin limits. Null when unknown. */
    val ipHash: String? = null,
    val deviceHash: String? = null,
)

/** Where a code request came from, as hashes (never the raw IP or device ID). */
data class OtpOrigin(val ipHash: String?, val deviceHash: String?)
