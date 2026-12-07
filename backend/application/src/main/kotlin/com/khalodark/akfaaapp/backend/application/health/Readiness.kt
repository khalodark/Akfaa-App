package com.khalodark.akfaaapp.backend.application.health

/**
 * Whether this instance can take traffic: the database answers and its schema has at least the
 * version this build ships. A newer schema is fine, because migrations are backward-compatible
 * (expand, then contract) and run before a rollout (docs/CI_CD.md).
 */
data class Readiness(
    val databaseReachable: Boolean,
    val schemaVersion: String?,
    val expectedSchemaVersion: String?,
) {
    val ready: Boolean
        get() = databaseReachable &&
            schemaVersion != null &&
            expectedSchemaVersion != null &&
            compareVersions(schemaVersion, expectedSchemaVersion) >= 0

    private fun compareVersions(a: String, b: String): Int {
        val left = a.split('.').map { it.toInt() }
        val right = b.split('.').map { it.toInt() }
        return (0 until maxOf(left.size, right.size))
            .map { index -> left.getOrElse(index) { 0 }.compareTo(right.getOrElse(index) { 0 }) }
            .firstOrNull { it != 0 } ?: 0
    }
}

/** Port: checks the dependencies the instance needs to serve requests. Never throws. */
fun interface ReadinessProbe {
    /** Checks the dependencies now and describes the result. */
    suspend fun check(): Readiness
}
