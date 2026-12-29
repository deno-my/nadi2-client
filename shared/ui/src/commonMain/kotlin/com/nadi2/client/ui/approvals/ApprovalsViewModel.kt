package com.nadi2.client.ui.approvals

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.approvals.ApprovalMode
import com.nadi2.client.data.approvals.ApprovalReview
import com.nadi2.client.data.approvals.ApprovalRule
import com.nadi2.client.data.approvals.ApprovalsApi
import com.nadi2.client.data.approvals.RuleReading
import com.nadi2.client.data.approvals.RuleUse
import com.nadi2.client.data.approvals.SpendingLimit
import com.nadi2.client.data.approvals.SpendingPayment
import com.nadi2.client.data.approvals.SpendingPeriod
import com.nadi2.client.data.approvals.SpendingStatus
import com.nadi2.client.data.approvals.parseSpendingAmount
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.BotMessage
import com.nadi2.client.ui.botLoadText
import com.nadi2.client.ui.botWriteText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A rule being written: a new one, or [rule] in other words. [scope] runs the readings [api] gives of it. */
@Stable
class RuleEditor(val rule: ApprovalRule?, sentence: String, private val api: ApprovalsApi, private val scope: CoroutineScope, val deviceId: String? = rule?.deviceId) {
    val text = TextFieldState(sentence)

    val sentence: String get() = text.text.toString().trim()

    private var lastCheck by mutableStateOf<RuleCheck?>(null)
    private var checking: Job? = null

    /** How what is written now is read; null until that is asked. A reading of older words would describe a rule that is no longer there. */
    val check: RuleCheck? get() = lastCheck?.takeIf { it.sentence == sentence }

    val tooBroad: Boolean get() = check?.reading?.tooBroad == true

    /** Something is written, and nothing in how it is read stops it. */
    val canSave: Boolean get() = sentence.isNotEmpty() && check?.reading?.blocksSaving != true

    /** Asks how the model reads what is written, once the person has stopped for a moment. */
    fun check() {
        val sentence = sentence
        if (rule?.editable == false || sentence == lastCheck?.sentence) return
        checking?.cancel()
        lastCheck = if (sentence.isEmpty()) null else RuleCheck(sentence)
        if (sentence.isNotEmpty()) checking = scope.launch {
            val reading = api.preview(sentence, deviceId)
            if (lastCheck?.sentence == sentence) lastCheck = RuleCheck(sentence, reading.getOrNull(), failed = reading is Nadi2Result.Failure)
        }
    }

    fun close() {
        checking?.cancel()
    }
}

/** How the model reads [sentence]; no [reading] yet while it is asked, and [failed] when it could not be. */
data class RuleCheck(val sentence: String, val reading: RuleReading? = null, val failed: Boolean = false)

class LimitEditor(val before: SpendingLimit?) {
    val text = TextFieldState(before?.let { limit -> (limit.amount / 100).toString() + (limit.amount % 100).let { if (it == 0L) "" else "." + it.toString().padStart(2, '0') } }.orEmpty())

    val amount: Long? get() = parseSpendingAmount(text.text.toString())
}

data class RuleLog(val uses: List<RuleUse> = emptyList(), val cursor: String? = null, val loading: Boolean = true, val error: BotMessage? = null)

enum class ApprovalsPage { RULE, LIMIT, LOG }

data class ApprovalsState(
    /** Null until it is read. */
    val review: ApprovalReview? = null,
    val rules: List<ApprovalRule>? = null,
    val loadError: BotMessage? = null,
    val saving: Boolean = false,
    val problem: BotMessage? = null,
    /** The rule just saved was there already. */
    val alreadySaved: Boolean = false,
    /** The word on what Ask does to allowing rules was read. */
    val noticeSeen: Boolean = false,
    val page: ApprovalsPage? = null,
    val editor: RuleEditor? = null,
    val spending: SpendingStatus? = null,
    val payments: List<SpendingPayment> = emptyList(),
    val limit: LimitEditor? = null,
    val currency: String = SpendingLimit.CURRENCIES.first(),
    val period: SpendingPeriod = SpendingPeriod.MONTH,
    val log: RuleLog? = null,
) {
    val mode: ApprovalMode? get() = review?.mode

    /** Auto needs a model to approve; it stays listed while chosen, so the choice shows. */
    val modes: List<ApprovalMode> get() = ApprovalMode.entries.filter { it != ApprovalMode.AUTO || review?.checkerAvailable == true || mode == ApprovalMode.AUTO }

    /** In Ask, rules that allow wait for Auto, which is said once. */
    val tellsOfWaiting: Boolean get() = mode == ApprovalMode.ASK && !noticeSeen && rules.orEmpty().any { it.effect == ApprovalRule.ALLOW && !it.appliesIn(ApprovalMode.ASK) }
}

/** Settings, Approvals: when bots ask, the rules, what the rules approved, and the spending limit. */
class ApprovalsViewModel(
    private val api: ApprovalsApi,
    private val preferences: LocalPreferences,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(ApprovalsState(noticeSeen = preferences.boolean(NOTICE_KEY) == true))

    val state: StateFlow<ApprovalsState> = mutableState.asStateFlow()

    fun load() {
        scope.launch {
            val review = api.review()
            val rules = api.rules()
            val error = (review as? Nadi2Result.Failure)?.error ?: (rules as? Nadi2Result.Failure)?.error
            mutableState.update {
                if (it.saving) it else it.copy(review = review.getOrNull() ?: it.review, rules = rules.getOrNull() ?: it.rules, loadError = error?.botLoadText())
            }
        }
        scope.launch {
            val spending = api.spending().getOrNull() ?: return@launch
            mutableState.update { it.copy(spending = spending) }
            if (spending.shown) api.payments().getOrNull()?.let { payments -> mutableState.update { it.copy(payments = payments) } }
        }
    }

    fun back(): Boolean {
        if (state.value.page == null) return false
        if (!state.value.saving) close()
        return true
    }

    private fun close() {
        state.value.editor?.close()
        mutableState.update { it.copy(page = null, editor = null, limit = null, log = null, problem = null) }
    }

    fun setMode(mode: ApprovalMode) {
        val before = state.value.review ?: return
        if (before.mode == mode || state.value.saving) return
        mutableState.update { it.copy(review = before.copy(mode = mode)) }
        save(undo = { it.copy(review = before) }) {
            when (val saved = api.setMode(mode)) {
                is Nadi2Result.Success -> null.also { mutableState.update { it.copy(review = saved.value) } }
                is Nadi2Result.Failure -> saved.error
            }
        }
    }

    fun noticeRead() {
        preferences.setBoolean(NOTICE_KEY, true)
        mutableState.update { it.copy(noticeSeen = true) }
    }

    /** Opens a new rule, which may start with an [example], or [rule] to read, change or delete. */
    fun openRule(rule: ApprovalRule? = null, example: String = "") {
        if (state.value.saving) return
        val editor = RuleEditor(rule, rule?.sentence ?: example, api, scope)
        mutableState.update { it.copy(page = ApprovalsPage.RULE, editor = editor, problem = null, alreadySaved = false) }
    }

    fun saveRule() {
        val editor = state.value.editor ?: return
        val sentence = editor.sentence
        if (!editor.canSave) return
        val rule = editor.rule
        save(then = ::closed) {
            if (rule?.isSentence == true) return@save (api.update(rule.id, sentence) as? Nadi2Result.Failure)?.error
            when (val made = api.create(sentence, rule?.deviceId)) {
                is Nadi2Result.Failure -> made.error
                is Nadi2Result.Success -> {
                    // An older rule is written again in words: the new one first, so nothing is lost if the old one stays.
                    if (rule == null) mutableState.update { it.copy(alreadySaved = made.value) }
                    rule?.let { (api.remove(it) as? Nadi2Result.Failure)?.error }
                }
            }
        }
    }

    fun deleteRule() {
        val rule = state.value.editor?.rule ?: return
        save(then = ::closed) {
            when (val removed = api.remove(rule)) {
                is Nadi2Result.Success -> null.also { mutableState.update { it.copy(rules = it.rules?.filter { old -> old.id != rule.id || old.kind != rule.kind }) } }
                is Nadi2Result.Failure -> removed.error
            }
        }
    }

    private fun closed() {
        close()
        load()
    }

    fun openLimit() = mutableState.update {
        val limit = it.spending?.limit
        it.copy(page = ApprovalsPage.LIMIT, limit = LimitEditor(limit), currency = limit?.currency ?: SpendingLimit.CURRENCIES.first(), period = limit?.period ?: SpendingPeriod.MONTH, problem = null)
    }

    fun setCurrency(currency: String) = mutableState.update { it.copy(currency = currency) }

    fun setPeriod(period: SpendingPeriod) = mutableState.update { it.copy(period = period) }

    fun saveLimit() {
        val now = state.value
        setLimit(SpendingLimit(now.limit?.amount ?: return, now.currency, now.period))
    }

    fun removeLimit() = setLimit(null)

    private fun setLimit(limit: SpendingLimit?) = save(then = ::close) {
        when (val saved = api.setSpendingLimit(limit)) {
            is Nadi2Result.Success -> null.also { mutableState.update { it.copy(spending = saved.value) } }
            is Nadi2Result.Failure -> saved.error
        }
    }

    fun openLog() {
        mutableState.update { it.copy(page = ApprovalsPage.LOG, log = RuleLog()) }
        readLog(null)
    }

    fun moreLog() {
        val log = state.value.log ?: return
        if (log.loading) return
        mutableState.update { it.copy(log = log.copy(loading = true, error = null)) }
        readLog(log.cursor)
    }

    private fun readLog(cursor: String?) {
        scope.launch {
            val page = api.uses(cursor)
            mutableState.update { state ->
                val log = state.log ?: return@update state
                state.copy(
                    log = when (page) {
                        is Nadi2Result.Success -> RuleLog(log.uses + page.value.uses.filter { it.decision == "allow" && log.uses.none { old -> old.id == it.id } }, page.value.nextCursor, loading = false)
                        is Nadi2Result.Failure -> log.copy(loading = false, error = page.error.botLoadText())
                    },
                )
            }
        }
    }

    /** Runs one change at a time; [undo] puts back what it showed too soon, and [then] follows one that went through. */
    private fun save(undo: (ApprovalsState) -> ApprovalsState = { it }, then: () -> Unit = {}, change: suspend () -> Nadi2Error?) {
        if (state.value.saving) return
        mutableState.update { it.copy(saving = true, problem = null) }
        scope.launch {
            val error = change()
            mutableState.update { (if (error != null) undo(it) else it).copy(saving = false, problem = error?.botWriteText()) }
            if (error == null) then()
        }
    }

    private companion object {
        const val NOTICE_KEY = "approvals.ask.notice"
    }
}
