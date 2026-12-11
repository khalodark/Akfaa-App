package com.khalodark.akfaaapp.backend.api.jobs

import com.khalodark.akfaaapp.backend.application.idempotency.IdempotencyStore
import com.khalodark.akfaaapp.backend.application.jobs.AcceptProposal
import com.khalodark.akfaaapp.backend.application.jobs.AdminQueries
import com.khalodark.akfaaapp.backend.application.jobs.AssignWorker
import com.khalodark.akfaaapp.backend.application.jobs.CancelJob
import com.khalodark.akfaaapp.backend.application.jobs.ConfirmPayment
import com.khalodark.akfaaapp.backend.application.jobs.CounterPropose
import com.khalodark.akfaaapp.backend.application.jobs.DecideProvider
import com.khalodark.akfaaapp.backend.application.jobs.DecideQuote
import com.khalodark.akfaaapp.backend.application.jobs.DeclineRequest
import com.khalodark.akfaaapp.backend.application.jobs.JobDeps
import com.khalodark.akfaaapp.backend.application.jobs.JobQueries
import com.khalodark.akfaaapp.backend.application.jobs.OpenDispute
import com.khalodark.akfaaapp.backend.application.jobs.ProviderBalanceQuery
import com.khalodark.akfaaapp.backend.application.jobs.RateJob
import com.khalodark.akfaaapp.backend.application.jobs.RecordAdjustment
import com.khalodark.akfaaapp.backend.application.jobs.RecordCliqPayment
import com.khalodark.akfaaapp.backend.application.jobs.RecordJobEvent
import com.khalodark.akfaaapp.backend.application.jobs.ReportProviderNoShow
import com.khalodark.akfaaapp.backend.application.jobs.RequestVisit
import com.khalodark.akfaaapp.backend.application.jobs.ResolveDispute
import com.khalodark.akfaaapp.backend.application.jobs.ResolveLateCheck
import com.khalodark.akfaaapp.backend.application.jobs.SendQuote

/** The use cases the job, provider and admin routes call; routes stay thin: parse, call, map. */
data class JobEndpoints(
    val request: RequestVisit,
    val counter: CounterPropose,
    val accept: AcceptProposal,
    val decline: DeclineRequest,
    val cancel: CancelJob,
    val assign: AssignWorker,
    val event: RecordJobEvent,
    val sendQuote: SendQuote,
    val decideQuote: DecideQuote,
    val confirmPayment: ConfirmPayment,
    val reportNoShow: ReportProviderNoShow,
    val rate: RateJob,
    val openDispute: OpenDispute,
    val resolveLateCheck: ResolveLateCheck,
    val resolveDispute: ResolveDispute,
    val decideProvider: DecideProvider,
    val cliqPayment: RecordCliqPayment,
    val adjustment: RecordAdjustment,
    val balance: ProviderBalanceQuery,
    val queries: JobQueries,
    val adminQueries: AdminQueries,
    val idempotency: IdempotencyStore,
) {
    companion object {
        /** Builds every endpoint over one set of job ports. */
        fun create(deps: JobDeps, idempotency: IdempotencyStore) = JobEndpoints(
            RequestVisit(deps), CounterPropose(deps), AcceptProposal(deps), DeclineRequest(deps), CancelJob(deps),
            AssignWorker(deps), RecordJobEvent(deps), SendQuote(deps), DecideQuote(deps), ConfirmPayment(deps),
            ReportProviderNoShow(deps), RateJob(deps), OpenDispute(deps), ResolveLateCheck(deps), ResolveDispute(deps),
            DecideProvider(deps), RecordCliqPayment(deps), RecordAdjustment(deps), ProviderBalanceQuery(deps),
            JobQueries(deps), AdminQueries(deps), idempotency,
        )
    }
}
