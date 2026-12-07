package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.backend.application.auth.OtpCodeGenerator
import java.security.SecureRandom

/** [OtpCodeGenerator] drawing each digit from the JDK's CSPRNG, so every code is equally likely. */
class SecureRandomOtpCodeGenerator(private val codeLength: Int) : OtpCodeGenerator {
    private val random = SecureRandom()

    override fun next(): String = buildString(codeLength) { repeat(codeLength) { append(random.nextInt(DIGITS)) } }

    private companion object {
        const val DIGITS = 10
    }
}
