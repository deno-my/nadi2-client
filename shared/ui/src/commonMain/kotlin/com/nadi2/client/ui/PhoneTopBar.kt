package com.nadi2.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.components.GlassButton
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.PlainTextField
import com.nadi2.client.ui.components.glass
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.boards_search_close
import com.nadi2.client.ui.resources.home_search
import com.nadi2.client.ui.resources.home_search_all
import com.nadi2.client.ui.spaces.spaceWords
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * The row on top of a phone's home: [leading] and [trailing] at the sides, and [title] in the middle of the screen, or
 * as near to it as the sides leave room for. A longer title gets what is between them.
 */
@Composable
internal fun PhoneTopBar(leading: @Composable () -> Unit, title: (@Composable () -> Unit)?, trailing: @Composable () -> Unit, start: Dp, end: Dp, modifier: Modifier = Modifier) = Layout(
    { Box { leading() }; Box { title?.invoke() }; Box { trailing() } },
    modifier.fillMaxWidth(),
) { (first, middle, last), limits ->
    val gap = Nadi2Spacing.sm.roundToPx()
    val loose = limits.copy(minWidth = 0, minHeight = 0)
    val left = first.measure(loose)
    val right = last.measure(loose)
    val from = start.roundToPx() + left.width + gap
    val to = limits.maxWidth - end.roundToPx() - right.width - gap
    val name = middle.measure(loose.copy(maxWidth = (to - from).coerceAtLeast(0)))
    val height = maxOf(left.height, name.height, right.height)
    layout(limits.maxWidth, height) {
        left.placeRelative(start.roundToPx(), (height - left.height) / 2)
        name.placeRelative(((limits.maxWidth - name.width) / 2).coerceAtMost(to - name.width).coerceAtLeast(from), (height - name.height) / 2)
        right.placeRelative(limits.maxWidth - end.roundToPx() - right.width, (height - right.height) / 2)
    }
}

/** What the place that shows on a phone can search: the [text] typed for it, and what the field says. */
@Stable
internal class PlaceSearch(val text: TextFieldState) {
    var words: String by mutableStateOf("")

    /** Empties [text], and at once whatever follows it. */
    var clear: () -> Unit = text::clearText
}

/**
 * The search of a phone's home, which opens in the top bar: of the place that shows where that has one
 * ([OffersSearch]), and otherwise of the chats of every Space, whose words are [chats].
 */
@Stable
internal class PhoneSearch(private val chats: TextFieldState) {
    private enum class Of { PLACE, CHATS }

    private var open by mutableStateOf(if (chats.text.isBlank()) null else Of.CHATS)

    /** The search of the place that shows. */
    var place: PlaceSearch? by mutableStateOf(null)
        private set

    /** The person opened it, so its field takes the keyboard; not so one found open with words in it. */
    var asked: Boolean = false
        private set

    /** Where the person types; null while the search is closed. */
    val typed: TextFieldState?
        get() = when (open) {
            Of.CHATS -> chats
            Of.PLACE -> place?.text
            null -> null
        }

    val isOpen: Boolean get() = typed != null

    /** The chats of every Space are searched, also over a place that is not the chats. */
    val inChats: Boolean get() = open == Of.CHATS

    fun open() {
        asked = true
        open = if (place != null) Of.PLACE else Of.CHATS
    }

    /** Closes it and forgets the words. */
    fun close() {
        when (open) {
            Of.CHATS -> chats.clearText()
            Of.PLACE -> place?.clear?.invoke()
            null -> Unit
        }
        open = null
    }

    fun offer(search: PlaceSearch) {
        place = search
        // It was left with words, which still narrow what shows.
        if (open == null && search.text.text.isNotEmpty()) {
            asked = false
            open = Of.PLACE
        }
    }

    fun withdraw(search: PlaceSearch) {
        if (place !== search) return
        place = null
        if (open == Of.PLACE) open = null
    }
}

/** Has the top bar search the place this is in: [text] is typed there, [words] say what it searches, and [clear] ends it. */
@Composable
internal fun OffersSearch(search: PhoneSearch, text: TextFieldState, words: String, clear: () -> Unit = text::clearText) {
    val own = remember(text) { PlaceSearch(text) }
    SideEffect {
        own.words = words
        own.clear = clear
    }
    DisposableEffect(search, own) {
        search.offer(own)
        onDispose { search.withdraw(own) }
    }
}

/** What [search] searches, or would once it opens: "Search files in Work". */
@Composable
internal fun searchWords(search: PhoneSearch): String =
    search.place?.words?.takeIf { it.isNotEmpty() && !search.inChats } ?: spaceWords(Res.string.home_search, Res.string.home_search_all)

/** The open search in the place of a phone's top bar: the field, and a button that closes it. */
@Composable
internal fun PhoneSearchField(search: PhoneSearch, text: TextFieldState, modifier: Modifier = Modifier, focus: FocusRequester = remember { FocusRequester() }) {
    val colors = Nadi2Theme.colors
    LaunchedEffect(text) { if (search.asked) focus.requestFocus() }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        Row(
            Modifier.weight(1f).heightIn(min = Nadi2Layout.touchTarget).glass(CircleShape).padding(horizontal = Nadi2Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            Nadi2Icon(Nadi2Icons.Search, 17.dp, colors.mutedForeground)
            PlainTextField(text, searchWords(search), Nadi2Theme.type.control, Modifier.weight(1f).focusRequester(focus), placeholderColor = colors.mutedForeground)
        }
        GlassButton(Nadi2Icons.X, stringResource(Res.string.boards_search_close), search::close)
    }
}
