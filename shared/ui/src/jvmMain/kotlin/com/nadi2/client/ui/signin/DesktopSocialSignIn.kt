package com.nadi2.client.ui.signin

import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.BrowserAuthLauncher
import com.nadi2.client.data.auth.SignInOptions
import com.nadi2.client.data.auth.SocialCredential
import com.nadi2.client.data.auth.SocialProvider
import com.nadi2.client.data.auth.SocialSignIn
import com.nadi2.client.data.auth.googleCredential

/** Google's page in the computer's browser, and on a Mac Apple's own sheet ([apple]; null elsewhere). */
class DesktopSocialSignIn(
    private val browser: BrowserAuthLauncher,
    private val apple: (suspend () -> Nadi2Result<SocialCredential?>)? = if (MacAppleSignIn.available) MacAppleSignIn::credential else null,
) : SocialSignIn {
    override val providers: Set<SocialProvider> = setOfNotNull(SocialProvider.APPLE.takeIf { apple != null }, SocialProvider.GOOGLE)

    override suspend fun credential(provider: SocialProvider, options: SignInOptions): Nadi2Result<SocialCredential?> = when (provider) {
        SocialProvider.APPLE -> apple?.invoke() ?: Nadi2Result.Success(null)
        SocialProvider.GOOGLE -> googleCredential(options.googleClientId, browser)
    }
}
