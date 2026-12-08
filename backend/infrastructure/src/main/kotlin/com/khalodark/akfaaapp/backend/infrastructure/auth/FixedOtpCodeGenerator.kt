package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.backend.application.auth.OtpCodeGenerator

/**
 * Demo mode (ADR-019): every code is [code], so testers sign in without SMS. The code is still hashed,
 * expires and counts against the limits like any other. Never allowed in production (AppConfig).
 */
class FixedOtpCodeGenerator(private val code: String, codeLength: Int) : OtpCodeGenerator {
    init {
        require(code.length == codeLength && code.all { it in '0'..'9' }) { "The demo code must be $codeLength digits." }
    }

    override fun next(): String = code
}
