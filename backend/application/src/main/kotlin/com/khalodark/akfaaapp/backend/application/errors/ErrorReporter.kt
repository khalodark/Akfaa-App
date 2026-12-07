package com.khalodark.akfaaapp.backend.application.errors

/** Port: sends unexpected errors to error tracking (ADR-012). Must never throw. */
fun interface ErrorReporter {
    fun report(cause: Throwable, requestId: String?)

    companion object {
        /** Error tracking is off. */
        val None = ErrorReporter { _, _ -> }
    }
}
