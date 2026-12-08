package com.khalodark.akfaaapp.shared.apicontract.auth

import kotlinx.serialization.Serializable

// Bodies of the /api/v1/auth endpoints (API.md §2). Shared by the backend and the apps, so both sides
// always agree. Times are ISO-8601 UTC strings.

/** `POST /auth/otp/request`: send a sign-in code. [deviceId] feeds the per-device send limit. */
@Serializable
data class OtpRequestBody(val phone: String, val deviceId: String)

/** A code was sent; it stops working at [expiresAt], and a new one may be asked for at [resendAt]. */
@Serializable
data class OtpRequestedResponse(val expiresAt: String, val resendAt: String)

/** `POST /auth/otp/verify`: the code the user typed, for the phone it was sent to. */
@Serializable
data class OtpVerifyBody(val phone: String, val code: String, val deviceId: String)

/** `POST /auth/token/refresh`: swap a refresh token for a new pair. */
@Serializable
data class RefreshBody(val refreshToken: String)

/**
 * The signed-in user as the session sees them. [roles] are `CUSTOMER`, `PROVIDER_OWNER`, ….
 * [profileComplete] is false until the first-sign-in profile step (name + terms) is done.
 */
@Serializable
data class SessionUser(val id: String, val app: String, val roles: List<String>, val profileComplete: Boolean)

/** Answer of verify and refresh: the tokens to store securely, and who they belong to. */
@Serializable
data class SessionTokensResponse(
    val accessToken: String,
    val accessTokenExpiresAt: String,
    val refreshToken: String,
    val refreshTokenExpiresAt: String,
    val user: SessionUser,
)

/** `GET /me`: the caller's account. [phone] is their own number, in E.164; [displayName] is null before the profile step. */
@Serializable
data class MeResponse(
    val id: String,
    val phone: String,
    val app: String,
    val roles: List<String>,
    val displayName: String?,
    val profileComplete: Boolean,
)

/** `PUT /me/profile`: the first-sign-in profile step. [acceptTerms] must be true. */
@Serializable
data class ProfileBody(val displayName: String, val acceptTerms: Boolean)

/** Development only, `POST /dev/otp-inbox`: which phone's last code to read. */
@Serializable
data class DevOtpInboxBody(val phone: String)

/** Development only: the last code sent to the phone. */
@Serializable
data class DevOtpInboxResponse(val code: String)
