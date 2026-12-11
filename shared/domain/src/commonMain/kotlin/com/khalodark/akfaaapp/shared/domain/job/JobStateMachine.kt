package com.khalodark.akfaaapp.shared.domain.job

import com.khalodark.akfaaapp.shared.domain.job.JobActor.ADMIN
import com.khalodark.akfaaapp.shared.domain.job.JobActor.CUSTOMER
import com.khalodark.akfaaapp.shared.domain.job.JobActor.PROVIDER_OWNER
import com.khalodark.akfaaapp.shared.domain.job.JobActor.PROVIDER_WORKER
import com.khalodark.akfaaapp.shared.domain.job.JobActor.SYSTEM
import com.khalodark.akfaaapp.shared.domain.job.JobStatus.*

/** Something that moves a job between statuses (REQUIREMENTS.md §6.2). */
sealed interface JobEvent {
    data object SubmitRequest : JobEvent
    data object CounterPropose : JobEvent
    data object AcceptProposal : JobEvent
    data object Decline : JobEvent
    data object ExpireProposal : JobEvent
    data object CancelByCustomer : JobEvent
    data object CancelByProvider : JobEvent
    data object AssignWorker : JobEvent
    data object StartTravel : JobEvent
    data object Arrive : JobEvent
    data object SendQuote : JobEvent
    data object ApproveQuote : JobEvent
    data object RejectQuote : JobEvent
    data object Complete : JobEvent

    /**
     * Cash received (provider) or payment confirmed (customer). PAID needs both: the use case keeps the
     * job where it is until the second confirmation arrives.
     */
    data object ConfirmPayment : JobEvent
    data object MarkCustomerNotHome : JobEvent
    data object DeclareProviderNoShow : JobEvent
    data object OpenDispute : JobEvent

    /** An admin closes a dispute: to a terminal status, or back to [previous], the status before it. */
    data class ResolveDispute(val to: JobStatus, val previous: JobStatus) : JobEvent

    companion object {
        /** Every event without parameters, for tables and tests. */
        val simple: List<JobEvent> = listOf(
            SubmitRequest, CounterPropose, AcceptProposal, Decline, ExpireProposal, CancelByCustomer, CancelByProvider,
            AssignWorker, StartTravel, Arrive, SendQuote, ApproveQuote, RejectQuote, Complete, ConfirmPayment,
            MarkCustomerNotHome, DeclareProviderNoShow, OpenDispute,
        )
    }
}

/** The outcome of asking whether an event may happen. */
sealed interface Transition {
    /** The event is allowed and moves the job to [to]. */
    data class Allowed(val to: JobStatus) : Transition

    /** The event cannot happen from the job's current status (HTTP 409). */
    data object NotFromStatus : Transition

    /** The status allows the event, but not for this actor (HTTP 403). */
    data object RoleNotAllowed : Transition

    /** The job is disputed: only an admin resolution moves it (HTTP 409). */
    data object Frozen : Transition
}

/**
 * The approved job lifecycle as a pure table. Time, GPS, provider type and assignment checks are not
 * here: the use cases apply those policies before asking this table.
 */
object JobStateMachine {
    private class Rule(val from: Set<JobStatus>, val to: JobStatus, val actors: Set<JobActor>)

    private val provider = setOf(PROVIDER_OWNER, PROVIDER_WORKER)
    private val negotiable = setOf(REQUESTED, NEGOTIATING)
    private val booked = setOf(SCHEDULED, WORKER_ASSIGNED)

    /** Statuses a dispute can be opened from: any non-terminal job that has a provider. */
    private val disputable = JobStatus.entries.filter { !it.isTerminal && it != AI_INTAKE && it != DISPUTED }.toSet()

    private val rules: Map<JobEvent, Rule> = mapOf(
        JobEvent.SubmitRequest to Rule(setOf(AI_INTAKE), REQUESTED, setOf(CUSTOMER)),
        JobEvent.CounterPropose to Rule(negotiable, NEGOTIATING, setOf(CUSTOMER, PROVIDER_OWNER)),
        JobEvent.AcceptProposal to Rule(negotiable, SCHEDULED, setOf(CUSTOMER, PROVIDER_OWNER)),
        JobEvent.Decline to Rule(negotiable, DECLINED, setOf(PROVIDER_OWNER)),
        JobEvent.ExpireProposal to Rule(negotiable, EXPIRED, setOf(SYSTEM)),
        JobEvent.CancelByCustomer to Rule(negotiable + booked, CANCELLED_BY_CUSTOMER, setOf(CUSTOMER)),
        JobEvent.CancelByProvider to Rule(booked, CANCELLED_BY_PROVIDER, setOf(PROVIDER_OWNER)),
        JobEvent.AssignWorker to Rule(setOf(SCHEDULED, WORKER_ASSIGNED), WORKER_ASSIGNED, setOf(PROVIDER_OWNER)),
        JobEvent.StartTravel to Rule(booked, ON_THE_WAY, provider),
        JobEvent.Arrive to Rule(setOf(ON_THE_WAY), ARRIVED, provider),
        JobEvent.SendQuote to Rule(setOf(ARRIVED, IN_PROGRESS), QUOTE_SENT, provider),
        JobEvent.ApproveQuote to Rule(setOf(QUOTE_SENT), IN_PROGRESS, setOf(CUSTOMER)),
        JobEvent.RejectQuote to Rule(setOf(QUOTE_SENT), QUOTE_REJECTED, setOf(CUSTOMER)),
        JobEvent.Complete to Rule(setOf(ARRIVED, QUOTE_SENT, IN_PROGRESS), COMPLETED, provider),
        JobEvent.ConfirmPayment to Rule(setOf(COMPLETED, QUOTE_REJECTED), PAID, provider + CUSTOMER + SYSTEM),
        JobEvent.MarkCustomerNotHome to Rule(setOf(ARRIVED), CUSTOMER_NOT_HOME, provider),
        JobEvent.DeclareProviderNoShow to Rule(booked + ON_THE_WAY, PROVIDER_NO_SHOW, setOf(ADMIN)),
        JobEvent.OpenDispute to Rule(disputable, DISPUTED, setOf(CUSTOMER, PROVIDER_OWNER)),
    )

    /** Whether [actor] may apply [event] to a job in [from], and where it leads. */
    fun transition(from: JobStatus, event: JobEvent, actor: JobActor): Transition {
        if (event is JobEvent.ResolveDispute) return resolve(from, event, actor)
        val rule = rules.getValue(event)
        // Role first: a role that may never do this event is refused the same way whatever the status.
        return when {
            actor !in rule.actors -> Transition.RoleNotAllowed
            from == DISPUTED -> Transition.Frozen
            from !in rule.from -> Transition.NotFromStatus
            else -> Transition.Allowed(rule.to)
        }
    }

    private fun resolve(from: JobStatus, event: JobEvent.ResolveDispute, actor: JobActor): Transition = when {
        from != DISPUTED -> Transition.NotFromStatus
        actor != ADMIN -> Transition.RoleNotAllowed
        event.to.isTerminal || event.to == event.previous -> Transition.Allowed(event.to)
        else -> Transition.NotFromStatus
    }
}
