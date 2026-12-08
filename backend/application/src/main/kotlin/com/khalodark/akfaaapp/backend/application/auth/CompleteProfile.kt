package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.Clock
import kotlin.uuid.Uuid

/** Outcome of the first-sign-in profile step. */
sealed interface ProfileResult {
    data class Completed(val user: User) : ProfileResult
    data object NameInvalid : ProfileResult
    data object TermsNotAccepted : ProfileResult
    data object UserNotFound : ProfileResult
}

/**
 * Use case: the first-sign-in profile step (design page 2 without email or password, ADR-009). Stores
 * the name, tidied of extra spaces, and when the terms were accepted. Validated here, not trusted from apps.
 */
class CompleteProfile(private val users: UserRepository, private val clock: Clock) {

    suspend operator fun invoke(userId: Uuid, name: String, acceptTerms: Boolean): ProfileResult {
        val displayName = name.trim().split(WHITESPACE).joinToString(" ")
        if (displayName.length > MAX_NAME_LENGTH || displayName.count(Char::isLetter) < MIN_NAME_LETTERS) {
            return ProfileResult.NameInvalid
        }
        if (!acceptTerms) return ProfileResult.TermsNotAccepted
        val user = users.completeProfile(userId, displayName, clock.now()) ?: return ProfileResult.UserNotFound
        return ProfileResult.Completed(user)
    }

    companion object {
        /** Long enough for four-part Arabic names; also the `users.display_name` check (V007). */
        const val MAX_NAME_LENGTH = 60

        /** "Li" is a real name; digits or punctuation alone are not. */
        const val MIN_NAME_LETTERS = 2

        private val WHITESPACE = Regex("\\s+")
    }
}
