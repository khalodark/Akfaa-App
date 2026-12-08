package com.khalodark.akfaaapp.client.data.auth

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiProblem
import com.khalodark.akfaaapp.client.core.network.ApiProblemException
import com.khalodark.akfaaapp.client.core.network.SessionStore
import com.khalodark.akfaaapp.client.core.network.toStoredSession
import com.khalodark.akfaaapp.client.core.platform.SecureStore
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpRequestBody
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpRequestedResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpVerifyBody
import com.khalodark.akfaaapp.shared.apicontract.auth.SessionTokensResponse
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import io.ktor.client.call.body
import io.ktor.client.request.post
import com.khalodark.akfaaapp.shared.apicontract.auth.ProfileBody
import com.khalodark.akfaaapp.shared.apicontract.auth.MeResponse
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** [AuthRepository] over the backend API; the session itself lives in [sessions] (secure storage). */
class RemoteAuthRepository(
    private val api: ApiClient,
    private val sessions: SessionStore,
    private val secureStore: SecureStore,
) : AuthRepository {

    override val session: Flow<SessionState> = sessions.changes.map { stored ->
        if (stored == null) SessionState.SignedOut else SessionState.SignedIn(stored.userId, stored.app, stored.roles, stored.profileComplete)
    }

    override suspend fun requestCode(phone: PhoneNumber): CodeRequest = try {
        val sent = api.http.post("api/v1/auth/otp/request") {
            contentType(ContentType.Application.Json)
            setBody(OtpRequestBody(phone.e164, deviceId()))
        }.body<OtpRequestedResponse>()
        CodeRequest.Sent(resendAt = Instant.parse(sent.resendAt), expiresAt = Instant.parse(sent.expiresAt))
    } catch (failure: Exception) {
        CodeRequest.Failed(failure.toAuthError())
    }

    override suspend fun verifyCode(phone: PhoneNumber, code: String): CodeVerification = try {
        val tokens = api.http.post("api/v1/auth/otp/verify") {
            contentType(ContentType.Application.Json)
            setBody(OtpVerifyBody(phone.e164, code, deviceId()))
        }.body<SessionTokensResponse>()
        sessions.save(tokens.toStoredSession())
        api.forgetCachedTokens()
        CodeVerification.SignedIn
    } catch (failure: Exception) {
        CodeVerification.Failed(failure.toAuthError())
    }

    override suspend fun completeProfile(name: String, acceptTerms: Boolean): ProfileUpdate = try {
        val me = api.http.put("api/v1/me/profile") {
            contentType(ContentType.Application.Json)
            setBody(ProfileBody(name, acceptTerms))
        }.body<MeResponse>()
        sessions.current()?.let { sessions.save(it.copy(profileComplete = me.profileComplete)) }
        ProfileUpdate.Saved
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        ProfileUpdate.Failed(failure.toProfileError())
    }

    override suspend fun signOut() {
        try {
            api.http.post("api/v1/auth/logout")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Offline or already ended: the tokens are wiped below either way, and expire on their own.
        }
        sessions.clear()
        api.forgetCachedTokens()
    }

    /** A random ID for this installation, kept in secure storage; the backend uses it for send limits. */
    @OptIn(ExperimentalUuidApi::class)
    private suspend fun deviceId(): String =
        secureStore.get(DEVICE_ID_KEY) ?: Uuid.random().toString().also { secureStore.put(DEVICE_ID_KEY, it) }

    companion object {
        /** Secure-storage key of the installation's device ID. */
        const val DEVICE_ID_KEY = "device_id"
    }
}

/** Maps a failed call to an [AuthError]; cancellation is never swallowed. */
private fun Exception.toAuthError(): AuthError {
    if (this is CancellationException) throw this
    val problem = (this as? ApiProblemException)?.problem ?: return AuthError.NoConnection
    return problem.toAuthError()
}

/** Maps a failed profile call to a [ProfileError]. */
private fun Exception.toProfileError(): ProfileError = when ((this as? ApiProblemException)?.problem?.code) {
    null -> ProfileError.NoConnection
    "profile.name_invalid" -> ProfileError.NameInvalid
    "profile.terms_required" -> ProfileError.TermsRequired
    else -> ProfileError.Unexpected
}

private fun ApiProblem.toAuthError(): AuthError = when (code) {
    "auth.otp_too_soon" -> AuthError.TooSoon(retryAt)
    "auth.otp_rate_limited" -> AuthError.RateLimited(retryAt)
    "auth.otp_locked" -> AuthError.Locked(retryAt)
    "auth.otp_wrong" -> AuthError.WrongCode(attemptsLeft)
    "auth.otp_expired" -> AuthError.CodeExpired
    "auth.otp_not_found" -> AuthError.NoActiveCode
    "auth.phone_invalid" -> AuthError.InvalidPhone
    "auth.app_not_allowed" -> AuthError.NotAllowed
    "account.blocked" -> AuthError.AccountBlocked
    else -> AuthError.Unexpected
}
