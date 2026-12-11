package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.MutableClock
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class OtpUseCasesTest {

    private val start = Instant.parse("2026-12-07T09:00:00Z")
    private val clock = MutableClock(start)
    private val repository = InMemoryOtpChallengeRepository()
    private val sender = RecordingOtpSender()
    private val policy = OtpPolicy(maxSendsPerIpPerHour = 20, maxSendsPerDevicePerHour = 8)
    private val phone = PhoneNumber.fromE164("+962791234567")!!
    private val otherPhone = PhoneNumber.fromE164("+962781234567")!!
    private val origin = OtpOrigin(ipHash = "ip-1", deviceHash = "device-1")

    private fun request(codes: List<String> = List(30) { "12345${it % 10}" }) =
        RequestOtp(repository, sender, FixedOtpCodeGenerator(*codes.toTypedArray()), FakeOtpHasher, clock, policy)

    private val verify = VerifyOtp(repository, FakeOtpHasher, clock, policy)

    // --- Request ---------------------------------------------------------------------------------

    @Test
    fun `a request sends a fresh code and stores only its hash`() = runTest {
        val result = request(listOf("482913"))(phone, origin)

        val sent = assertIs<OtpRequestResult.Sent>(result)
        assertEquals(start + 5.minutes, sent.expiresAt)
        assertEquals(start + 60.seconds, sent.resendAt)
        assertEquals(listOf(phone to "482913"), sender.sent)
        val stored = repository.challenges.single()
        assertFalse("482913" == stored.codeHash, "the code must not be stored as is")
        assertEquals(FakeOtpHasher.hash(phone, "482913"), stored.codeHash)
        assertEquals("ip-1", stored.ipHash)
        assertEquals("device-1", stored.deviceHash)
    }

    @Test
    fun `a resend inside 60 seconds is refused with the time it is allowed`() = runTest {
        val request = request()
        request(phone, origin)
        clock.advanceBy(59.seconds)

        assertEquals(OtpRequestResult.TooSoon(retryAt = start + 60.seconds), request(phone, origin))
        clock.advanceBy(1.seconds)
        assertIs<OtpRequestResult.Sent>(request(phone, origin))
    }

    @Test
    fun `at most 5 codes per phone per hour`() = runTest {
        val request = request()
        repeat(5) {
            assertIs<OtpRequestResult.Sent>(request(phone, origin.copy(ipHash = "ip-$it", deviceHash = "d-$it")))
            clock.advanceBy(61.seconds)
        }

        val limited = assertIs<OtpRequestResult.RateLimited>(request(phone, OtpOrigin("ip-x", "d-x")))
        assertEquals(start + 1.hours, limited.retryAt)
        assertEquals(5, sender.sent.size)
    }

    @Test
    fun `at most 10 codes per phone per day`() = runTest {
        val request = request()
        repeat(10) {
            assertIs<OtpRequestResult.Sent>(request(phone, OtpOrigin("ip-$it", "d-$it")))
            clock.advanceBy(13.minutes)
            if (it == 4) clock.advanceBy(1.hours)
        }

        val limited = assertIs<OtpRequestResult.RateLimited>(request(phone, OtpOrigin("ip-y", "d-y")))
        assertEquals(start + 24.hours, limited.retryAt)
    }

    @Test
    fun `one device cannot request codes for many phones`() = runTest {
        val request = request()
        val phones = (0..8).map { PhoneNumber.fromE164("+96279000000$it")!! }
        phones.take(8).forEachIndexed { i, it -> assertIs<OtpRequestResult.Sent>(request(it, OtpOrigin("ip-$i", "device-1"))) }

        val limited = assertIs<OtpRequestResult.RateLimited>(request(phones[8], OtpOrigin("ip-new", "device-1")))
        assertEquals(start + 1.hours, limited.retryAt)
        assertIs<OtpRequestResult.Sent>(request(phones[8], OtpOrigin("ip-new", "device-2")))
    }

    @Test
    fun `one IP cannot request codes for many phones`() = runTest {
        val request = request()
        repeat(policy.maxSendsPerIpPerHour) {
            assertIs<OtpRequestResult.Sent>(request(PhoneNumber.fromE164("+9627710000${10 + it}")!!, OtpOrigin("ip-1", "d-$it")))
        }

        assertIs<OtpRequestResult.RateLimited>(request(otherPhone, OtpOrigin("ip-1", "d-fresh")))
        assertIs<OtpRequestResult.Sent>(request(otherPhone, OtpOrigin("ip-2", "d-fresh")))
    }

    @Test
    fun `a request without IP or device is limited by phone only`() = runTest {
        assertIs<OtpRequestResult.Sent>(request()(phone, OtpOrigin(ipHash = null, deviceHash = null)))
    }

    // --- Verify ----------------------------------------------------------------------------------

    @Test
    fun `the right code verifies once and only once`() = runTest {
        request(listOf("482913"))(phone, origin)

        assertEquals(OtpVerifyResult.Verified(phone), verify(phone, "482913"))
        assertEquals(OtpVerifyResult.NoActiveCode, verify(phone, "482913"))
    }

    @Test
    fun `a code for another phone does not verify`() = runTest {
        request(listOf("482913"))(phone, origin)

        assertEquals(OtpVerifyResult.NoActiveCode, verify(otherPhone, "482913"))
    }

    @Test
    fun `a wrong code counts an attempt and says how many are left`() = runTest {
        request(listOf("482913"))(phone, origin)

        assertEquals(OtpVerifyResult.WrongCode(attemptsLeft = 4), verify(phone, "000000"))
        assertEquals(OtpVerifyResult.WrongCode(attemptsLeft = 3), verify(phone, "000001"))
    }

    @Test
    fun `a code expires after 5 minutes`() = runTest {
        request(listOf("482913"))(phone, origin)
        clock.advanceBy(5.minutes)

        assertEquals(OtpVerifyResult.Expired, verify(phone, "482913"))
    }

    @Test
    fun `the fifth wrong code locks the phone for 15 minutes, even for the right code`() = runTest {
        val request = request(listOf("482913", "777777"))
        request(phone, origin)
        repeat(4) { verify(phone, "00000$it") }

        assertEquals(OtpVerifyResult.Locked(until = start + 15.minutes), verify(phone, "000009"))
        assertEquals(OtpVerifyResult.Locked(until = start + 15.minutes), verify(phone, "482913"))
        clock.advanceBy(2.minutes)
        assertEquals(OtpRequestResult.Locked(until = start + 15.minutes), request(phone, origin))

        clock.advanceBy(13.minutes)
        assertIs<OtpRequestResult.Sent>(request(phone, origin))
        assertEquals(OtpVerifyResult.Verified(phone), verify(phone, "777777"))
    }

    @Test
    fun `only the newest code counts after a resend`() = runTest {
        val request = request(listOf("111111", "222222"))
        request(phone, origin)
        clock.advanceBy(60.seconds)
        request(phone, origin)

        assertEquals(OtpVerifyResult.WrongCode(attemptsLeft = 4), verify(phone, "111111"))
        assertEquals(OtpVerifyResult.Verified(phone), verify(phone, "222222"))
    }

    @Test
    fun `no request means no active code`() = runTest {
        assertEquals(OtpVerifyResult.NoActiveCode, verify(phone, "482913"))
    }

    @Test
    fun `the default policy follows SECURITY md`() {
        val defaults = OtpPolicy(maxSendsPerIpPerHour = 1, maxSendsPerDevicePerHour = 1)
        assertEquals(6, defaults.codeLength)
        assertEquals(5.minutes, defaults.codeTtl)
        assertEquals(5, defaults.maxAttempts)
        assertEquals(60.seconds, defaults.resendAfter)
        assertEquals(5, defaults.maxSendsPerPhonePerHour)
        assertEquals(10, defaults.maxSendsPerPhonePerDay)
        assertEquals(15.minutes, defaults.lockout)
        assertTrue(defaults.codeLength > 0)
    }
}
