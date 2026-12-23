package com.nadi2.client.ui

import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.onboarding.PlanStatus
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.data.settings.ZoneStep
import com.nadi2.client.data.settings.keptZones
import com.nadi2.client.data.settings.zonePlace
import com.nadi2.client.data.settings.zoneStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the notices need to know of the signed-in person. [emailVerified] is null when the server does not say. */
data class NoticePerson(val email: String, val emailVerified: Boolean?, val timeZone: String?)

enum class EmailNotice { UNVERIFIED, SENT }

/** What `GET /billing/status` says about the space's credit. */
data class CreditStatus(val balanceUsd: Double?, val access: Boolean, val canManage: Boolean, val purchasesEnabled: Boolean?)

/** Credit is running low: [canManage] adds it, anyone else asks the owner. */
data class LowCredit(val canManage: Boolean)

/** Under this many dollars, credit is low. */
const val LOW_CREDIT_USD = 0.30

/** Whether [status] is low on credit: a space that runs on credit, can buy it, and has under [LOW_CREDIT_USD] left. */
fun lowCredit(status: CreditStatus): LowCredit? {
    val balance = status.balanceUsd ?: return null
    if (!status.access || status.purchasesEnabled == false || balance >= LOW_CREDIT_USD) return null
    return LowCredit(status.canManage)
}

data class HomeNotices(
    /** The banner over the chat list; null for none. */
    val email: EmailNotice? = null,
    val sending: Boolean = false,
    val emailError: Nadi2Error? = null,
    /** The place whose time the account could switch to; null when there is nothing to ask. */
    val place: String? = null,
    val switching: Boolean = false,
    val zoneFailed: Boolean = false,
    /** Credit is low and no computer allowance is left; null otherwise or where the server could not say. */
    val lowCredit: LowCredit? = null,
    /** The person manages the space's billing, so credit can be added from a chat's credit notice. */
    val canAddCredit: Boolean = false,
    /** The person manages the space's billing, so a plan that ended can be taken again. */
    val canManagePlan: Boolean = false,
)

/** The two things the app may have to say about the account: its email is not verified, and this device is in another time zone. */
class HomeNoticesViewModel(
    private val loadPerson: suspend () -> Nadi2Result<NoticePerson>,
    private val resendEmail: suspend (email: String) -> Nadi2Result<Unit>,
    private val saveZone: suspend (zone: String) -> Nadi2Result<Unit>,
    private val deviceZone: () -> String,
    private val preferences: LocalPreferences,
    /** Reads the space's credit; null where the app does not show credit. */
    private val loadCredit: (suspend () -> Nadi2Result<CreditStatus>)? = null,
    /** Reads the plan, which alone says what is left of the computer allowance. Asked only when credit is low. */
    private val loadPlan: (suspend () -> Nadi2Result<PlanStatus>)? = null,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(HomeNotices())

    val state: StateFlow<HomeNotices> = mutableState.asStateFlow()

    private var person: NoticePerson? = null
    private var checkedZone: String? = null

    /** Until the app starts again. */
    private var dismissed = false

    init {
        check()
    }

    /** The app is in front again: the email may have been verified meanwhile, or the device have travelled. */
    fun returned() {
        if (state.value.email != null || deviceZone() != checkedZone) check() else checkCredit()
    }

    /** Reads the credit again, as after a purchase or on coming back to the app. */
    fun checkCredit() {
        val load = loadCredit ?: return
        scope.launch {
            // A failed read keeps what was shown.
            val status = (load() as? Nadi2Result.Success)?.value ?: return@launch
            mutableState.update { it.copy(canAddCredit = status.canManage && status.purchasesEnabled != false, canManagePlan = status.canManage) }
            var low = lowCredit(status)
            if (low != null && loadPlan != null) {
                when (val plan = loadPlan()) {
                    is Nadi2Result.Success -> if (plan.value.hasComputerAllowance) low = null
                    // An older server has no plan to read, so no allowance either.
                    is Nadi2Result.Failure -> if ((plan.error as? Nadi2Error.Http)?.status != 404) return@launch
                }
            }
            mutableState.update { it.copy(lowCredit = low) }
        }
    }

    private fun check() {
        checkCredit()
        scope.launch {
            val device = deviceZone()
            val me = (loadPerson() as? Nadi2Result.Success)?.value ?: return@launch
            person = me
            checkedZone = device
            mutableState.update {
                val email = if (me.emailVerified != false || dismissed) null else it.email ?: EmailNotice.UNVERIFIED
                it.copy(email = email, emailError = it.emailError.takeIf { email != null })
            }
            when (zoneStep(device, me.timeZone, preferences.string(KEPT_ZONES))) {
                ZoneStep.NONE -> mutableState.update { it.copy(place = null, zoneFailed = false) }
                // Nobody chose the account's zone yet, so there is nothing to ask, and a failure is tried again next time.
                ZoneStep.ADOPT -> saveZone(device)
                ZoneStep.ASK -> mutableState.update { it.copy(place = zonePlace(device), zoneFailed = false) }
            }
        }
    }

    fun resend() {
        val email = person?.email ?: return
        if (state.value.sending || state.value.email != EmailNotice.UNVERIFIED) return
        mutableState.update { it.copy(sending = true, emailError = null) }
        scope.launch {
            val answer = resendEmail(email)
            mutableState.update {
                when (answer) {
                    is Nadi2Result.Success -> it.copy(sending = false, email = it.email?.let { EmailNotice.SENT })
                    is Nadi2Result.Failure -> it.copy(sending = false, emailError = answer.error)
                }
            }
        }
    }

    fun dismissEmail() {
        dismissed = true
        mutableState.update { it.copy(email = null, emailError = null) }
    }

    fun switchZone() {
        val zone = checkedZone ?: return
        if (state.value.switching) return
        mutableState.update { it.copy(switching = true, zoneFailed = false) }
        scope.launch {
            val saved = saveZone(zone) is Nadi2Result.Success
            mutableState.update { it.copy(switching = false, zoneFailed = !saved, place = it.place.takeIf { !saved }) }
        }
    }

    fun keepZone() {
        val device = checkedZone
        val account = person?.timeZone
        if (device != null && account != null) keep(preferences, device, account)
        mutableState.update { it.copy(place = null, zoneFailed = false) }
    }

    companion object {
        private const val KEPT_ZONES = "zones.kept"

        /** The person chose [zone] themselves, so a [device] in another one is not asked about. */
        fun keep(preferences: LocalPreferences, device: String, zone: String) = preferences.setString(KEPT_ZONES, keptZones(device, zone))
    }
}
