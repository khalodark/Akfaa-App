package com.khalodark.akfaaapp.client.customer.requests

import com.khalodark.akfaaapp.client.core.designsystem.StatusTone
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.time.Instant

/**
 * The chip tone of a job status: waiting on someone is Pending, a booked or running visit is Working,
 * ended well is Finished, and ended badly or frozen by a dispute is Cancelled.
 */
fun JobStatus.tone(): StatusTone = when (this) {
    JobStatus.ON_THE_WAY -> StatusTone.OnTheWay
    JobStatus.AI_INTAKE, JobStatus.REQUESTED, JobStatus.NEGOTIATING, JobStatus.QUOTE_SENT -> StatusTone.Pending
    JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED, JobStatus.ARRIVED, JobStatus.IN_PROGRESS,
    JobStatus.QUOTE_REJECTED, JobStatus.COMPLETED -> StatusTone.Working
    JobStatus.PAID -> StatusTone.Finished
    JobStatus.DECLINED, JobStatus.EXPIRED, JobStatus.CANCELLED_BY_CUSTOMER, JobStatus.CANCELLED_BY_PROVIDER,
    JobStatus.CUSTOMER_NOT_HOME, JobStatus.PROVIDER_NO_SHOW, JobStatus.DISPUTED -> StatusTone.Cancelled
}

/** The amount in dinars with three decimals (1 JOD = 1000 fils), e.g. "45.500"; the currency comes from the string resource. */
fun Money.dinars(): String {
    val sign = if (fils < 0) "-" else ""
    val whole = abs(fils) / FILS_PER_DINAR
    val rest = (abs(fils) % FILS_PER_DINAR).toString().padStart(3, '0')
    return "$sign$whole.$rest"
}

/** The time in Jordan as "yyyy-MM-dd HH:mm". Localized month names and digits come later (open item in the M1 report). */
fun Instant.ammanDateTime(): String {
    val local = toLocalDateTime(AMMAN)
    fun two(value: Int) = value.toString().padStart(2, '0')
    return "${local.year}-${two(local.month.ordinal + 1)}-${two(local.day)} ${two(local.hour)}:${two(local.minute)}"
}

private const val FILS_PER_DINAR = 1_000L
private val AMMAN = TimeZone.of("Asia/Amman")
