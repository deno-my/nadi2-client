package com.nadi2.client.data.affiliate

import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.Sha256
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.prefs.LocalPreferences
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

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
 * to add it to: an address may have to be verified first, or Apple or Google asked. It is no secret, but it
 * is for that account only, so a mark of its address is kept with it. Whoever else signs in here leaves it.
 */
class SignUpCode(private val preferences: LocalPreferences, private val now: () -> Instant = Clock.System::now) {
    /** As it was typed, also when it cannot be a code. Empty once an account could not take it any more. */
    val typed: String get() {
        val until = preferences.string(UNTIL)?.toLongOrNull() ?: return ""
        if (now().toEpochMilliseconds() >= until) clear()
        return preferences.string(CODE).orEmpty()
    }

    /** @param email The new account's address; null where Apple or Google will say it. */
    fun keep(typed: String, windowDays: Int, email: String?) {
        preferences.setString(CODE, affiliateCode(typed) ?: typed.trim().take(64))
        preferences.setString(DAYS, windowDays.toString())
        preferences.setString(UNTIL, (now() + windowDays.days).toEpochMilliseconds().toString())
        preferences.setString(FOR, email?.let(::mark).orEmpty())
    }

    fun clear() = listOf(CODE, DAYS, UNTIL, FOR).forEach { preferences.setString(it, "") }

    /** The account [add] was last asked for signed out. The code of someone else who signed up here stays. */
    fun clearTheirs() {
        if (preferences.string(FOR).orEmpty() in setOf("", asked)) clear()
    }

    private var asked: String? = null

    /** Nobody came back from Apple or Google, so there is no account the code could be for. */
    fun clearUnclaimed() {
        if (preferences.string(FOR).isNullOrEmpty()) clear()
    }

    /** Tells one address from another without keeping it. */
    private fun mark(email: String) = Sha256.digest(email.trim().lowercase().encodeToByteArray()).take(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    /**
     * Adds the kept code to the account of [api], whose address is [email]. Null when there is nothing to tell: no code, one of someone else, a server
     * without the program, or an account from before, which could not take one.
     */
    suspend fun add(api: AffiliateApi, email: suspend () -> Nadi2Result<String>): SignUpCodeAnswer? {
        val kept = typed.ifEmpty { return null }
        val theirs = mark(email().getOrNull() ?: return SignUpCodeAnswer.Later)
        asked = theirs
        when (preferences.string(FOR).orEmpty()) {
            "" -> preferences.setString(FOR, theirs)
            theirs -> Unit
            else -> return null
        }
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
        const val UNTIL = "affiliate.signup.until"
        const val FOR = "affiliate.signup.for"

        /** Said to an account from before, or to a member who owns nothing, neither of whom asked. */
        val Untold = setOf("NOT_FOUND", "FORBIDDEN", AffiliateRefusal.CODE_ALREADY_ADDED, AffiliateRefusal.CODE_WINDOW_CLOSED)
    }
}
