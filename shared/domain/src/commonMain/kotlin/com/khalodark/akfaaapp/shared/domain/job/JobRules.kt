package com.khalodark.akfaaapp.shared.domain.job

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.money.BasisPoints
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Result of checking a proposed visit time (open item O-1). */
sealed interface ProposalCheck {
    /** The proposal can be made; it expires at [expiresAt]. */
    data class Valid(val expiresAt: Instant) : ProposalCheck

    /** The visit is too close (or past) to leave time to answer before the cancellation cutoff. */
    data object TooSoon : ProposalCheck
}

/** Result of checking a "customer not home" report (REQUIREMENTS.md §7.3). */
sealed interface NotHomeCheck {
    data object Allowed : NotHomeCheck

    /** The 15-minute wait since arrival is not over; it ends at [availableAt]. */
    data class TooEarly(val availableAt: Instant) : NotHomeCheck

    /** The provider's position is not within the arrival radius of the job address. */
    data object NotAtAddress : NotHomeCheck

    /** No in-app message was sent to the customer after arrival. */
    data object NoMessage : NotHomeCheck
}

/**
 * The job and money rules with the admin-configurable values (platform_settings). Defaults are the
 * approved values (REQUIREMENTS.md §6-7, DATABASE.md platform_settings, open items O-1, O-10).
 */
data class JobRules(
    val visitFee: Money = Money(5_000),
    val commissionRate: BasisPoints = BasisPoints(2_000),
    val cancelCutoff: Duration = 2.hours,
    val lateThreshold: Duration = 30.minutes,
    val notHomeWait: Duration = 15.minutes,
    val commissionDue: Duration = 3.days,
    val noShowSuspendCount: Int = 3,
    val noShowSuspendWindow: Duration = 30.days,
    val arrivalRadiusMetres: Double = 150.0,
    val proposalLifetime: Duration = 24.hours,
    val paymentConfirmWindow: Duration = 24.hours,
) {
    /**
     * Whether a job in [status] may still be cancelled at [now]. Requests under negotiation always can;
     * booked visits only up to [cancelCutoff] before [scheduledStart].
     */
    fun canCancel(status: JobStatus, scheduledStart: Instant, now: Instant): Boolean = when (status) {
        JobStatus.REQUESTED, JobStatus.NEGOTIATING -> true
        JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED -> scheduledStart - now >= cancelCutoff
        else -> false
    }

    /** When an unanswered cash payment counts as confirmed: [paymentConfirmWindow] after the receipt (approved 2026-12-11). */
    fun paymentAutoConfirmAt(cashReceivedAt: Instant): Instant = cashReceivedAt + paymentConfirmWindow

    /** Whether the customer's time to confirm or dispute a cash payment is over. */
    fun isPaymentAutoConfirmed(cashReceivedAt: Instant, now: Instant): Boolean = now >= paymentAutoConfirmAt(cashReceivedAt)

    /** A proposal expires after [proposalLifetime] or at the cancellation cutoff, whichever is first (O-1). */
    fun checkProposal(proposedStart: Instant, now: Instant): ProposalCheck {
        val cutoff = proposedStart - cancelCutoff
        if (cutoff <= now) return ProposalCheck.TooSoon
        return ProposalCheck.Valid(minOf(now + proposalLifetime, cutoff))
    }

    /** When the admin late check opens if the provider has not arrived. */
    fun lateCheckAt(scheduledStart: Instant): Instant = scheduledStart + lateThreshold

    /** Whether the provider is late enough at [now] for a late check. */
    fun isLate(scheduledStart: Instant, now: Instant): Boolean = now >= lateCheckAt(scheduledStart)

    /** Whether [position] is within the arrival radius of the job [address] (O-10). */
    fun isAtAddress(address: GeoPoint, position: GeoPoint): Boolean = address.distanceMetresTo(position) <= arrivalRadiusMetres

    /** Checks a "customer not home" report: wait, position and message, in that order. */
    fun checkNotHome(arrivedAt: Instant, now: Instant, address: GeoPoint, position: GeoPoint, messagedAfterArrival: Boolean): NotHomeCheck {
        val availableAt = arrivedAt + notHomeWait
        return when {
            now < availableAt -> NotHomeCheck.TooEarly(availableAt)
            !isAtAddress(address, position) -> NotHomeCheck.NotAtAddress
            !messagedAfterArrival -> NotHomeCheck.NoMessage
            else -> NotHomeCheck.Allowed
        }
    }

    /**
     * The customer's discount for a provider no-show: half the visit fee for the provider's first
     * no-show, the whole fee from the second (counted across all customers, all time).
     */
    fun noShowDiscount(visitFee: Money, earlierNoShows: Int): Money =
        if (earlierNoShows == 0) visitFee.share(BasisPoints.HALF) else visitFee

    /** Whether the provider's no-shows (including the latest) reach the suspension count within the window before [now]. */
    fun shouldSuspend(noShowTimes: List<Instant>, now: Instant): Boolean =
        noShowTimes.count { it > now - noShowSuspendWindow && it <= now } >= noShowSuspendCount
}
