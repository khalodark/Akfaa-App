package com.khalodark.akfaaapp.client.feature.auth

import com.khalodark.akfaaapp.client.data.auth.SessionState
import kotlin.test.Test
import kotlin.test.assertEquals

class GateScreenTest {
    private fun signedIn(complete: Boolean) = SessionState.SignedIn("u-1", "CUSTOMER", listOf("CUSTOMER"), complete)

    @Test
    fun `the gate is blank while loading and shows sign-in when signed out`() {
        assertEquals(GateScreen.Loading, gateScreen(null, requireProfile = true))
        assertEquals(GateScreen.SignIn, gateScreen(SessionState.SignedOut, requireProfile = true))
    }

    @Test
    fun `an app that requires the profile shows it until it is complete`() {
        assertEquals(GateScreen.Profile, gateScreen(signedIn(complete = false), requireProfile = true))
        assertEquals(GateScreen.App, gateScreen(signedIn(complete = true), requireProfile = true))
    }

    @Test
    fun `an app that does not require the profile goes straight in`() {
        assertEquals(GateScreen.App, gateScreen(signedIn(complete = false), requireProfile = false))
    }
}
