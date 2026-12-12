package com.khalodark.akfaaapp.shared.domain.job

import com.khalodark.akfaaapp.shared.domain.job.JobActor.ADMIN
import com.khalodark.akfaaapp.shared.domain.job.JobActor.CUSTOMER
import com.khalodark.akfaaapp.shared.domain.job.JobActor.PROVIDER_OWNER
import com.khalodark.akfaaapp.shared.domain.job.JobActor.PROVIDER_WORKER
import com.khalodark.akfaaapp.shared.domain.job.JobActor.SYSTEM
import com.khalodark.akfaaapp.shared.domain.job.JobStatus.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Table-driven check of REQUIREMENTS.md §6.2 over every (status, event, role) combination. The
 * table below is written from the requirements, independently of [JobStateMachine].
 */
class JobStateMachineTest {

    /** One allowed row: from these statuses, by these roles, the event leads to [to]. */
    private data class Rule(val from: Set<JobStatus>, val to: JobStatus, val roles: Set<JobActor>)

    private val provider = setOf(PROVIDER_OWNER, PROVIDER_WORKER)
    private val terminal = setOf(PAID, DECLINED, EXPIRED, CANCELLED_BY_CUSTOMER, CANCELLED_BY_PROVIDER, CUSTOMER_NOT_HOME, PROVIDER_NO_SHOW)

    private val table: Map<JobEvent, Rule> = mapOf(
        JobEvent.SubmitRequest to Rule(setOf(AI_INTAKE), REQUESTED, setOf(CUSTOMER)),
        JobEvent.CounterPropose to Rule(setOf(REQUESTED, NEGOTIATING), NEGOTIATING, setOf(CUSTOMER, PROVIDER_OWNER)),
        JobEvent.AcceptProposal to Rule(setOf(REQUESTED, NEGOTIATING), SCHEDULED, setOf(CUSTOMER, PROVIDER_OWNER)),
        JobEvent.Decline to Rule(setOf(REQUESTED, NEGOTIATING), DECLINED, setOf(PROVIDER_OWNER)),
        JobEvent.ExpireProposal to Rule(setOf(REQUESTED, NEGOTIATING), EXPIRED, setOf(SYSTEM)),
        JobEvent.CancelByCustomer to Rule(setOf(REQUESTED, NEGOTIATING, SCHEDULED, WORKER_ASSIGNED), CANCELLED_BY_CUSTOMER, setOf(CUSTOMER)),
        JobEvent.CancelByProvider to Rule(setOf(SCHEDULED, WORKER_ASSIGNED), CANCELLED_BY_PROVIDER, setOf(PROVIDER_OWNER)),
        JobEvent.AssignWorker to Rule(setOf(SCHEDULED, WORKER_ASSIGNED), WORKER_ASSIGNED, setOf(PROVIDER_OWNER)),
        JobEvent.StartTravel to Rule(setOf(SCHEDULED, WORKER_ASSIGNED), ON_THE_WAY, provider),
        JobEvent.Arrive to Rule(setOf(ON_THE_WAY), ARRIVED, provider),
        JobEvent.SendQuote to Rule(setOf(ARRIVED, IN_PROGRESS), QUOTE_SENT, provider),
        JobEvent.ApproveQuote to Rule(setOf(QUOTE_SENT), IN_PROGRESS, setOf(CUSTOMER)),
        JobEvent.RejectQuote to Rule(setOf(QUOTE_SENT), QUOTE_REJECTED, setOf(CUSTOMER)),
        JobEvent.Complete to Rule(setOf(ARRIVED, QUOTE_SENT, IN_PROGRESS), COMPLETED, provider),
        JobEvent.ConfirmPayment to Rule(setOf(COMPLETED, QUOTE_REJECTED), PAID, setOf(CUSTOMER, SYSTEM) + provider),
        JobEvent.MarkCustomerNotHome to Rule(setOf(ARRIVED), CUSTOMER_NOT_HOME, provider),
        JobEvent.DeclareProviderNoShow to Rule(setOf(SCHEDULED, WORKER_ASSIGNED, ON_THE_WAY), PROVIDER_NO_SHOW, setOf(ADMIN)),
        JobEvent.OpenDispute to Rule(JobStatus.entries.toSet() - terminal - AI_INTAKE - DISPUTED, DISPUTED, setOf(CUSTOMER, PROVIDER_OWNER)),
    )

    /** Role first, so a role that may never do an event is refused the same way in every status. */
    private fun expected(status: JobStatus, event: JobEvent, role: JobActor): Transition {
        val rule = table.getValue(event)
        return when {
            role !in rule.roles -> Transition.RoleNotAllowed
            status == DISPUTED -> Transition.Frozen
            status !in rule.from -> Transition.NotFromStatus
            else -> Transition.Allowed(rule.to)
        }
    }

    @Test
    fun `every status event and role combination matches the requirements table`() {
        assertEquals(table.keys, JobEvent.simple.toSet(), "the table covers every event")
        var checked = 0
        for (status in JobStatus.entries) for (event in JobEvent.simple) for (role in JobActor.entries) {
            assertEquals(expected(status, event, role), JobStateMachine.transition(status, event, role), "$status + $event by $role")
            checked++
        }
        assertEquals(JobStatus.entries.size * JobEvent.simple.size * JobActor.entries.size, checked)
    }

    @Test
    fun `terminal statuses are exactly the ones nothing leaves`() {
        assertEquals(terminal, JobStatus.entries.filter { it.isTerminal }.toSet())
    }

    @Test
    fun `an admin resolves a dispute to a terminal status or back to the previous one and nobody else can`() {
        for (previous in JobStatus.entries - terminal - DISPUTED - AI_INTAKE) for (to in JobStatus.entries) for (role in JobActor.entries) {
            val result = JobStateMachine.transition(DISPUTED, JobEvent.ResolveDispute(to = to, previous = previous), role)
            val want = when {
                role != ADMIN -> Transition.RoleNotAllowed
                to in terminal || to == previous -> Transition.Allowed(to)
                else -> Transition.NotFromStatus
            }
            assertEquals(want, result, "resolve $previous -> $to by $role")
        }
    }

    @Test
    fun `a dispute cannot be resolved when the job is not disputed`() {
        for (status in JobStatus.entries - DISPUTED) {
            assertEquals(Transition.NotFromStatus, JobStateMachine.transition(status, JobEvent.ResolveDispute(PAID, SCHEDULED), ADMIN))
        }
    }

    @Test
    fun `the happy path of a freelancer job reaches paid`() {
        val path = listOf(
            JobEvent.SubmitRequest to CUSTOMER, JobEvent.CounterPropose to PROVIDER_OWNER, JobEvent.AcceptProposal to CUSTOMER,
            JobEvent.StartTravel to PROVIDER_OWNER, JobEvent.Arrive to PROVIDER_OWNER, JobEvent.SendQuote to PROVIDER_OWNER,
            JobEvent.ApproveQuote to CUSTOMER, JobEvent.Complete to PROVIDER_OWNER, JobEvent.ConfirmPayment to PROVIDER_OWNER,
        )
        val end = path.fold(AI_INTAKE) { status, (event, role) ->
            (JobStateMachine.transition(status, event, role) as Transition.Allowed).to
        }
        assertEquals(PAID, end)
        assertTrue(end.isTerminal)
    }
}
