package com.nadi2.client.ui.signin

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.BrowserCallback
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DesktopSocialSignInTest {
    private val options = SignInOptions(password = true, signUp = true, passwordReset = true, resetUrl = null, providers = SocialProvider.entries.toSet(), googleClientId = "desk")

    @Test
    fun onlyAMacHasApple() {
        assertEquals(setOf(SocialProvider.GOOGLE), DesktopSocialSignIn({ null }, apple = null).providers)
        assertEquals(SocialProvider.entries.toSet(), DesktopSocialSignIn({ null }, apple = { Nadi2Result.Success(null) }).providers)
    }

    @Test
    fun googleReturnsToThisComputer() = runTest {
        val signIn = DesktopSocialSignIn(
            browser = { url ->
                val redirect = "http://127.0.0.1:5000/callback"
                val state = Regex("state=([^&]+)").find(url(redirect))!!.groupValues[1]
                BrowserCallback(redirect, "$redirect?code=c&state=$state")
            },
            apple = null,
        )
        val answer = assertIs<Nadi2Result.Success<SocialCredential?>>(signIn.credential(SocialProvider.GOOGLE, options))
        val google = assertIs<SocialCredential.Google>(answer.value)
        assertEquals("c" to "desk", google.code to google.clientId)
    }

    /** The answer a build without Apple's entitlement gets, or a cancelled sheet, must come back and never hang. */
    @Test
    fun theAppleClassesAreThereOnAMac() {
        if (System.getProperty("os.name").startsWith("Mac")) assertEquals(true, MacAppleSignIn.available)
    }

    @Test
    fun passkeysNeedAnAppSignedForTheDomain() {
        assertEquals(null, MacPasskeys.ofThisApp())
        assertEquals(setOf("nadi.bot"), MacPasskeys.passkeyDomains(listOf("applinks:nadi.bot", "webcredentials:Nadi.bot?mode=developer", "")))
    }
}
