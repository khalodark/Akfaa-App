package com.khalodark.akfaaapp.backend.infrastructure.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FixedOtpCodeGeneratorTest {

    @Test
    fun `every code is the configured demo code`() {
        val generator = FixedOtpCodeGenerator("123456", codeLength = 6)

        assertEquals(listOf("123456", "123456", "123456"), List(3) { generator.next() })
    }

    @Test
    fun `a demo code that is not all digits of the policy length is rejected`() {
        listOf("12345", "1234567", "12345a", "").forEach { code ->
            assertFailsWith<IllegalArgumentException>(code) { FixedOtpCodeGenerator(code, codeLength = 6) }
        }
    }
}
