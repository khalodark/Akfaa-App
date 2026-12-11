package com.khalodark.akfaaapp.backend.application.notifications

import kotlinx.coroutines.CancellationException
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * One message for one user: kept in their inbox and pushed to their devices. [dedupeKey] makes a
 * repeated send (a scheduler tick run twice) a no-op. [data] holds IDs only: no phone numbers, codes or locations.
 */
data class Notification(val userId: Uuid, val type: String, val dedupeKey: String, val data: Map<String, String> = emptyMap())

/** Port: the user's notification inbox (`notifications`). */
fun interface NotificationInbox {
    /** Stores [notification]; false when one with the same user and dedupe key is already stored. */
    suspend fun add(notification: Notification, at: Instant): Boolean
}

/** Port: push delivery to the user's devices (FCM/APNs). Not integrated yet: a fake stands in. */
fun interface PushSender {
    /** Sends [notification] to the user's registered devices; may throw on provider failure. */
    suspend fun send(notification: Notification)
}

/** Stores each notification once and pushes it; a failed push never undoes the stored inbox row. */
class Notifier(private val inbox: NotificationInbox, private val push: PushSender, private val onPushFailure: (Throwable) -> Unit = {}) {

    /** True when [notification] was new and was stored (and a push was attempted). */
    suspend fun notify(notification: Notification, at: Instant): Boolean {
        if (!inbox.add(notification, at)) return false
        try {
            push.send(notification)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onPushFailure(e)
        }
        return true
    }
}
