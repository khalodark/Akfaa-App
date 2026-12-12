package com.khalodark.akfaaapp.client.customer.requests

import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.*
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import org.jetbrains.compose.resources.StringResource

/** The customer-facing name of a job status, in the app's language. */
fun JobStatus.label(): StringResource = when (this) {
    JobStatus.AI_INTAKE -> Res.string.status_ai_intake
    JobStatus.REQUESTED -> Res.string.status_requested
    JobStatus.NEGOTIATING -> Res.string.status_negotiating
    JobStatus.SCHEDULED -> Res.string.status_scheduled
    JobStatus.WORKER_ASSIGNED -> Res.string.status_worker_assigned
    JobStatus.ON_THE_WAY -> Res.string.status_on_the_way
    JobStatus.ARRIVED -> Res.string.status_arrived
    JobStatus.QUOTE_SENT -> Res.string.status_quote_sent
    JobStatus.IN_PROGRESS -> Res.string.status_in_progress
    JobStatus.COMPLETED -> Res.string.status_completed
    JobStatus.PAID -> Res.string.status_paid
    JobStatus.DECLINED -> Res.string.status_declined
    JobStatus.EXPIRED -> Res.string.status_expired
    JobStatus.CANCELLED_BY_CUSTOMER -> Res.string.status_cancelled_by_customer
    JobStatus.CANCELLED_BY_PROVIDER -> Res.string.status_cancelled_by_provider
    JobStatus.CUSTOMER_NOT_HOME -> Res.string.status_customer_not_home
    JobStatus.PROVIDER_NO_SHOW -> Res.string.status_provider_no_show
    JobStatus.QUOTE_REJECTED -> Res.string.status_quote_rejected
    JobStatus.DISPUTED -> Res.string.status_disputed
}
