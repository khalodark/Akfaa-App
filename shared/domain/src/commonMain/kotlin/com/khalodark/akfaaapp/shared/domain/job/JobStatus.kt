package com.khalodark.akfaaapp.shared.domain.job

/** The approved job statuses (REQUIREMENTS.md §6.1). Stored by name, so names must never change. */
enum class JobStatus(val isTerminal: Boolean = false) {
    AI_INTAKE,
    REQUESTED,
    NEGOTIATING,
    SCHEDULED,
    WORKER_ASSIGNED,
    ON_THE_WAY,
    ARRIVED,
    QUOTE_SENT,
    IN_PROGRESS,
    COMPLETED,
    PAID(isTerminal = true),
    DECLINED(isTerminal = true),
    EXPIRED(isTerminal = true),
    CANCELLED_BY_CUSTOMER(isTerminal = true),
    CANCELLED_BY_PROVIDER(isTerminal = true),
    CUSTOMER_NOT_HOME(isTerminal = true),
    PROVIDER_NO_SHOW(isTerminal = true),
    QUOTE_REJECTED,

    /** An open dispute freezes the job until an admin resolves it. */
    DISPUTED,
}

/** Who acts on a job. Workers act only on jobs assigned to them; the backend checks that membership. */
enum class JobActor { CUSTOMER, PROVIDER_OWNER, PROVIDER_WORKER, ADMIN, SYSTEM }
