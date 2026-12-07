package com.khalodark.akfaaapp.backend.infrastructure.logging

import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.ThrowableProxyUtil
import ch.qos.logback.core.encoder.EncoderBase
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * Logback encoder that writes one JSON object per line and passes every free-text field (message,
 * MDC values, exception text) through [LogRedactor]. Configured in the backend's `logback.xml`.
 */
class RedactingJsonEncoder : EncoderBase<ILoggingEvent>() {

    override fun headerBytes(): ByteArray? = null

    override fun footerBytes(): ByteArray? = null

    override fun encode(event: ILoggingEvent): ByteArray {
        val mdc = event.mdcPropertyMap.orEmpty()
        val json = buildJsonObject {
            put("timestamp", Instant.ofEpochMilli(event.timeStamp).toString())
            put("level", event.level.toString())
            put("logger", event.loggerName)
            put("thread", event.threadName)
            put("message", LogRedactor.redact(event.formattedMessage.orEmpty()))
            mdc[REQUEST_ID_KEY]?.let { put(REQUEST_ID_KEY, LogRedactor.redact(it)) }
            val otherMdc = mdc - REQUEST_ID_KEY
            if (otherMdc.isNotEmpty()) {
                put("mdc", buildJsonObject { otherMdc.forEach { (key, value) -> put(key, LogRedactor.redact(value)) } })
            }
            event.throwableProxy?.let { put("exception", LogRedactor.redact(ThrowableProxyUtil.asString(it))) }
        }
        return (json.toString() + "\n").toByteArray(Charsets.UTF_8)
    }

    companion object {
        /** MDC key set by the request ID plugin (Ktor CallLogging `callIdMdc`). */
        const val REQUEST_ID_KEY = "requestId"
    }
}
