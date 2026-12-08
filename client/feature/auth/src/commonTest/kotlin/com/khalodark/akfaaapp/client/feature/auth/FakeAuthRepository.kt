package com.khalodark.akfaaapp.client.feature.auth

import com.khalodark.akfaaapp.client.data.auth.AuthRepository
import com.khalodark.akfaaapp.client.data.auth.CodeRequest
import com.khalodark.akfaaapp.client.data.auth.CodeVerification
import com.khalodark.akfaaapp.client.data.auth.SessionState
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.flow.MutableStateFlow

/** [AuthRepository] that records calls and answers with whatever the test queues. */
class FakeAuthRepository : AuthRepository {
    override val session = MutableStateFlow<SessionState>(SessionState.SignedOut)
    val requested = mutableListOf<PhoneNumber>()
    val verified = mutableListOf<Pair<PhoneNumber, String>>()
    var signOuts = 0
    var nextRequest: (PhoneNumber) -> CodeRequest = { error("no request answer queued") }
    var nextVerification: (String) -> CodeVerification = { CodeVerification.SignedIn }

    override suspend fun requestCode(phone: PhoneNumber): CodeRequest {
        requested += phone
        return nextRequest(phone)
    }

    override suspend fun verifyCode(phone: PhoneNumber, code: String): CodeVerification {
        verified += phone to code
        return nextVerification(code)
    }

    override suspend fun signOut() {
        signOuts++
        session.value = SessionState.SignedOut
    }
}
