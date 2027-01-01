package com.nadi2.client.data.affiliate

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.prefs.LocalPreferences

/** What became of the code typed while signing up. */
sealed interface SignUpCodeAnswer {
    data object Added : SignUpCodeAnswer

    /** [error] is null when it could not be a code at all. Another can be added within [windowDays] of signing up. */
    data class Refused(val error: Nadi2Error?, val windowDays: Int?) : SignUpCodeAnswer

    /** The server did not say. The code is still kept, to send again. */
    data object Later : SignUpCodeAnswer
}

/**
 * The code of who invited the person, kept on this device from the sign-up form until the account exists
 * to add it to: an address may have to be verified first, or Apple or Google asked. It is no secret.
 */
class SignUpCode(private val preferences: LocalPreferences) {
    /** As it was typed, also when it cannot be a code, so that the form shows it again. */
    val typed: String get() = preferences.string(CODE).orEmpty()

    fun keep(typed: String, windowDays: Int) {
        preferences.setString(CODE, affiliateCode(typed) ?: typed.trim().take(64))
        preferences.setString(DAYS, windowDays.toString())
    }

    fun clear() {
        preferences.setString(CODE, "")
        preferences.setString(DAYS, "")
    }

    /**
     * Adds the kept code to the account of [api]. Null when there is nothing to tell: no code, a server
     * without the program, or an account from before, which could not take one.
     */
    suspend fun add(api: AffiliateApi): SignUpCodeAnswer? {
        val kept = typed.ifEmpty { return null }
        val days = preferences.string(DAYS)?.toIntOrNull()
        val code = affiliateCode(kept)
        if (code == null) return when (val overview = api.overview()) {
            is Nadi2Result.Failure -> settled(overview.error) { null }
            is Nadi2Result.Success -> {
                clear()
                if (overview.value.addCodeUntil == null) null else SignUpCodeAnswer.Refused(null, days)
            }
        }
        return when (val answer = api.addCode(code)) {
            is Nadi2Result.Failure -> settled(answer.error) { error -> SignUpCodeAnswer.Refused(error, days).takeUnless { error.refusal in Untold } }
            is Nadi2Result.Success -> {
                clear()
                // Without the program the server takes any code and adds none.
                api.overview().getOrNull()?.let { if (it.addCodeUntil == null) SignUpCodeAnswer.Added else null }
            }
        }
    }

    private inline fun settled(error: Nadi2Error, final: (Nadi2Error) -> SignUpCodeAnswer?): SignUpCodeAnswer? {
        if (error.mayHaveGoneThrough || error is Nadi2Error.Unauthorized) return SignUpCodeAnswer.Later
        clear()
        return final(error)
    }

    private companion object {
        const val CODE = "affiliate.signup.code"
        const val DAYS = "affiliate.signup.days"

        /** Said to an account from before, or to a member who owns nothing, neither of whom asked. */
        val Untold = setOf("NOT_FOUND", "FORBIDDEN", AffiliateRefusal.CODE_ALREADY_ADDED, AffiliateRefusal.CODE_WINDOW_CLOSED)
    }
}
