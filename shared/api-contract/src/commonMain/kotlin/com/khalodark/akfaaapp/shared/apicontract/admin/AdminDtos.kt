package com.khalodark.akfaaapp.shared.apicontract.admin

import com.khalodark.akfaaapp.shared.apicontract.jobs.MoneyDto
import kotlinx.serialization.Serializable

/** `POST /admin/providers/{id}/<decision>`: a reason, required to reject, warn, suspend or block. */
@Serializable
data class ProviderDecisionBody(val reason: String? = null)

/** A provider account after an admin decision. */
@Serializable
data class ProviderAccountResponse(val id: String, val type: String, val status: String, val statusReason: String? = null)

/** `POST /admin/providers/{id}/payments`: a CliQ transfer received. */
@Serializable
data class CliqPaymentBody(val amountFils: Long, val reference: String? = null)

/** `POST /admin/providers/{id}/adjustments` and `/admin/customers/{id}/adjustments`: signed, with a reason. */
@Serializable
data class AdjustmentBody(val amountFils: Long, val reason: String)

/** One provider ledger entry; [dueAt] is set on debts. */
@Serializable
data class LedgerEntryDto(val type: String, val amount: MoneyDto, val dueAt: String? = null)

/** `GET /provider/balance` and the answer to a CliQ payment. Negative balance = the provider owes. */
@Serializable
data class ProviderBalanceResponse(
    val providerId: String,
    val balance: MoneyDto,
    val overdue: MoneyDto,
    val blocked: Boolean,
    val entries: List<LedgerEntryDto>,
)

/** An open late check in the admin queue. */
@Serializable
data class LateCheckDto(val id: String, val jobId: String, val openedAt: String)

/** `GET /admin/late-checks`. */
@Serializable
data class LateCheckListResponse(val items: List<LateCheckDto>)

/** `POST /admin/late-checks/{id}/resolve`: MORE_TIME (with [newEta]), ARRIVED or NO_SHOW. */
@Serializable
data class LateCheckResolveBody(val outcome: String, val newEta: String? = null)

/** An open dispute in the admin queue. */
@Serializable
data class DisputeDto(val id: String, val jobId: String, val openedBy: String, val reason: String, val previousJobStatus: String)

/** `GET /admin/disputes`. */
@Serializable
data class DisputeListResponse(val items: List<DisputeDto>)

/** `POST /admin/disputes/{id}/resolve`: the job's status afterwards and a note. */
@Serializable
data class DisputeResolveBody(val to: String, val note: String? = null)
