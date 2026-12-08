package com.khalodark.akfaaapp.client.core.network

import kotlin.time.Instant

/**
 * An error answer from the backend: its HTTP [status] and stable [code] (API.md §1), which the UI maps
 * to a localized message. [retryAt] and [attemptsLeft] come with rate limits and wrong codes.
 */
data class ApiProblem(
    val status: Int,
    val code: String,
    val retryAt: Instant? = null,
    val attemptsLeft: Int? = null,
) {
    companion object {
        /** The code used when an error response carries no problem details (for example from a proxy). */
        const val UNKNOWN_CODE = "unknown"
    }
}

/** Thrown by [ApiClient] calls that the backend answered with an error. */
class ApiProblemException(val problem: ApiProblem) : Exception("API error ${problem.status} ${problem.code}")
