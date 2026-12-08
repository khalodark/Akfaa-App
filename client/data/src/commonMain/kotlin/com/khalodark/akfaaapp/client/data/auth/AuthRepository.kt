package com.khalodark.akfaaapp.client.data.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

/** Whether this app has a signed-in user. */
sealed interface SessionState {
    /** No session on this device: show sign-in. */
    data object SignedOut : SessionState

    /**
     * Signed in to this app with these [roles] (`CUSTOMER`, `PROVIDER_OWNER`, …). [profileComplete] is
     * false until the first-sign-in profile step (name + terms) is done.
     */
    data class SignedIn(val userId: String, val app: String, val roles: List<String>, val profileComplete: Boolean) : SessionState
}

/** Why a sign-in step failed, in terms the screens can explain. */
sealed interface AuthError {
    /** A code was sent moments ago; a new one may be asked for at [retryAt]. */
    data class TooSoon(val retryAt: Instant?) : AuthError

    /** Too many codes for this phone, device or network; try again at [retryAt]. */
    data class RateLimited(val retryAt: Instant?) : AuthError

    /** Too many wrong codes; the phone is locked until [until]. */
    data class Locked(val until: Instant?) : AuthError

    /** The code is wrong; [attemptsLeft] more tries before the lock. */
    data class WrongCode(val attemptsLeft: Int?) : AuthError

    /** The code is older than its 5 minutes. */
    data object CodeExpired : AuthError

    /** No code is waiting for this phone (used or never sent). */
    data object NoActiveCode : AuthError

    /** The backend refused the number. */
    data object InvalidPhone : AuthError

    /** This phone may not use this app (the admin app needs an allowlisted phone). */
    data object NotAllowed : AuthError

    /** The account is suspended or deleted. */
    data object AccountBlocked : AuthError

    /** The backend could not be reached. */
    data object NoConnection : AuthError

    /** Anything else; the screen shows a generic message. */
    data object Unexpected : AuthError
}

/** Result of asking for a sign-in code. */
sealed interface CodeRequest {
    /** Sent: it works until [expiresAt], and a new one may be asked for at [resendAt]. */
    data class Sent(val resendAt: Instant, val expiresAt: Instant) : CodeRequest

    /** Not sent, because of [error]. */
    data class Failed(val error: AuthError) : CodeRequest
}

/** Result of checking a sign-in code. */
sealed interface CodeVerification {
    /** Signed in; [AuthRepository.session] now reports it. */
    data object SignedIn : CodeVerification

    /** Not signed in, because of [error]. */
    data class Failed(val error: AuthError) : CodeVerification
}

/** Why the profile step was not saved. The backend validates; the screen only explains. */
sealed interface ProfileError {
    /** The name needs 2 to 60 characters with at least 2 letters. */
    data object NameInvalid : ProfileError

    /** The terms were not accepted. */
    data object TermsRequired : ProfileError

    /** The backend could not be reached. */
    data object NoConnection : ProfileError

    /** Anything else; try again later. */
    data object Unexpected : ProfileError
}

/** Result of saving the profile step. */
sealed interface ProfileUpdate {
    /** Saved; the session now has a complete profile. */
    data object Saved : ProfileUpdate

    /** Not saved, because of [error]. */
    data class Failed(val error: ProfileError) : ProfileUpdate
}

/** Phone and one-time-code sign-in for one app (API.md §2, Auth). The backend decides everything. */
interface AuthRepository {
    /** The session state now and after every change, including a session the backend ended. */
    val session: Flow<SessionState>

    /** Asks the backend to text a code to [phone]. */
    suspend fun requestCode(phone: PhoneNumber): CodeRequest

    /** Checks [code] for [phone] and, when it is right, stores the new session. */
    suspend fun verifyCode(phone: PhoneNumber, code: String): CodeVerification

    /** Saves the first-sign-in profile step; on success [session] reports the profile complete. */
    suspend fun completeProfile(name: String, acceptTerms: Boolean): ProfileUpdate

    /** Ends the session on the backend when it can be reached, and always wipes the tokens here. */
    suspend fun signOut()
}
