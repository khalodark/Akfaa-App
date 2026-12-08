package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import java.util.concurrent.ConcurrentHashMap

/**
 * Development only: the last code "sent" to each phone, kept in memory so developers can sign in
 * without an SMS vendor. It is bound, and its endpoint served, only in the development environment.
 */
class DevOtpInbox {
    private val latest = ConcurrentHashMap<PhoneNumber, String>()

    /** Remembers [code] as the newest for [phone]. */
    fun put(phone: PhoneNumber, code: String) {
        latest[phone] = code
    }

    /** The newest code for [phone], or null if none was sent since the server started. */
    fun latest(phone: PhoneNumber): String? = latest[phone]
}
