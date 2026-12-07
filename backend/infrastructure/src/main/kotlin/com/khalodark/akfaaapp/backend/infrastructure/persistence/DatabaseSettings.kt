package com.khalodark.akfaaapp.backend.infrastructure.persistence

/** Connection settings for the PostgreSQL database. */
class DatabaseSettings(
    val url: String,
    val user: String,
    val password: String,
    val maxPoolSize: Int,
) {
    /** Never prints the password. */
    override fun toString(): String = "DatabaseSettings(url=$url, user=$user, password=***, maxPoolSize=$maxPoolSize)"
}
