package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.backend.application.auth.DevOtpInbox
import com.khalodark.akfaaapp.backend.application.auth.OtpSender
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import org.slf4j.LoggerFactory

/**
 * The development [OtpSender] until an SMS vendor is chosen (open item O-7): it puts the code in the
 * [DevOtpInbox] and logs only that a code was sent, to the masked number. It never logs the code.
 */
class DevOtpSender(private val inbox: DevOtpInbox) : OtpSender {
    private val log = LoggerFactory.getLogger(DevOtpSender::class.java)

    override suspend fun send(phone: PhoneNumber, code: String) {
        inbox.put(phone, code)
        log.info("Development OTP for {} is in the dev inbox (POST /dev/otp-inbox)", phone.masked)
    }
}
