package com.nadi2.client.ui.needsyou

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.data.approvals.AppApiApprovals
import com.nadi2.client.data.needsyou.NeedsYouStore
import com.nadi2.client.data.needsyou.WaitingCardsApi
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.cards.CardRules
import com.nadi2.client.ui.cards.AskFormState
import com.nadi2.client.ui.cards.DraftFormState
import com.nadi2.client.ui.cards.RuleCards
import com.nadi2.client.ui.cards.ToolFormState
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter

/** The cards that wait for the person in every Space of the account, kept up to date while the home is open. */
@Stable
internal class NeedsYou(
    private val transportIn: (spaceId: String, sideChatId: String?) -> AppApiTransport,
    /** A card may have begun or stopped to wait. */
    private val changes: Flow<Unit>,
) : ViewModel() {
    /** Answers run here, and go on when the page leaves the screen. */
    val scope: CoroutineScope get() = viewModelScope

    val store = NeedsYouStore({ spaceId -> WaitingCardsApi(spaceId) { sideChatId -> transportIn(spaceId, sideChatId) } }, viewModelScope)

    /** What is filled in on the page's cards so far. */
    val forms = HashMap<String, ToolFormState>()
    val drafts = HashMap<String, DraftFormState>()
    val asks = HashMap<String, AskFormState>()

    private val rules = HashMap<String, CardRules>()

    /** "Always allow..." on the cards of a Space. */
    fun rulesIn(spaceId: String): CardRules = rules.getOrPut(spaceId) {
        CardRules(AppApiApprovals(transportIn(spaceId, null)), RuleCards.of(store), viewModelScope)
    }

    /** Reads what waits in [spaceIds] now, when the app is looked at again, and as cards come and go. */
    @Composable
    fun KeepRead(spaceIds: List<String>) {
        val window = LocalWindowInfo.current
        LaunchedEffect(this, spaceIds) { store.refresh(spaceIds) }
        LaunchedEffect(this) { snapshotFlow { window.isWindowFocused }.drop(1).filter { it }.collect { store.refreshSoon(everywhere = true) } }
        LaunchedEffect(this) { changes.collect { store.refreshSoon() } }
        // It also tells of the start that already was, when the list is read anyway.
        val started = remember(this) { booleanArrayOf(false) }
        LifecycleEventEffect(Lifecycle.Event.ON_START) {
            if (started[0]) store.refreshSoon(everywhere = true)
            started[0] = true
        }
        // The server tells nobody that a tool's form was filled in or ran out.
        val state = store.state.collectAsState()
        val forms by remember(this) { derivedStateOf { state.value.spaces.values.any { space -> space.cards.any { it.card is MessagePart.ToolQuestion } } } }
        if (forms) LaunchedEffect(this) {
            while (true) {
                delay(FORMS_EVERY)
                store.refreshSoon()
            }
        }
    }

    private companion object {
        val FORMS_EVERY = 20.seconds
    }
}

/** The home's [NeedsYou]; null where the server cannot list what waits. */
internal val LocalNeedsYou = staticCompositionLocalOf<NeedsYou?> { null }
