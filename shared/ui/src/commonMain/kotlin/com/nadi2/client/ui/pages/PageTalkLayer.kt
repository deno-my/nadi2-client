package com.nadi2.client.ui.pages

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.nadi2.client.data.pages.PageCitation
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.quotes.MAX_CITES
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.page_publish_failed
import com.nadi2.client.ui.resources.page_published
import com.nadi2.client.ui.resources.page_routine_again
import com.nadi2.client.ui.resources.page_routine_body
import com.nadi2.client.ui.resources.page_routine_changed
import com.nadi2.client.ui.resources.page_routine_failed
import com.nadi2.client.ui.resources.page_routine_gone
import com.nadi2.client.ui.resources.page_routine_run
import com.nadi2.client.ui.resources.page_routine_started
import com.nadi2.client.ui.resources.page_routine_title
import com.nadi2.client.ui.resources.page_routine_unsure
import com.nadi2.client.ui.resources.page_unsaved
import org.jetbrains.compose.resources.stringResource

/** What the open page of [host] needs of the screen: its question before a routine runs, its notices, links and the clipboard. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
internal fun PageTalkLayer(host: PageHost, onNotice: (String) -> Unit) {
    val talk = host.talk ?: return
    val links = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // Read here, as what only an effect reads does not run it again.
    val visible = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    SideEffect {
        talk.visible = visible
        talk.openLink = { runCatching { links.openUri(it) } }
        talk.copy = { text -> runCatching { clipboard.setText(AnnotatedString(text)) }.isSuccess }
    }
    val tell by rememberUpdatedState(onNotice)
    talk.notice?.let {
        val words = stringResource(
            when (it) {
                PageNotice.ROUTINE_STARTED -> Res.string.page_routine_started
                PageNotice.ROUTINE_GONE -> Res.string.page_routine_gone
                PageNotice.ROUTINE_CHANGED -> Res.string.page_routine_changed
                PageNotice.ROUTINE_FAILED -> Res.string.page_routine_failed
                PageNotice.UNSAVED -> Res.string.page_unsaved
                PageNotice.PUBLISHED -> Res.string.page_published
                PageNotice.PUBLISH_FAILED -> Res.string.page_publish_failed
            },
        )
        LaunchedEffect(talk, it, words) {
            // Empty while the language's words are read.
            if (words.isNotEmpty()) {
                tell(words)
                talk.notice = null
            }
        }
    }
    talk.routine?.let { run ->
        Nadi2Dialog(talk::leaveRoutine) {
            ConfirmContent(
                stringResource(Res.string.page_routine_title), stringResource(Res.string.page_routine_body, run.preview.name),
                stringResource(if (run.unsure) Res.string.page_routine_again else Res.string.page_routine_run),
                onConfirm = { talk.run(run) }, onDismiss = talk::leaveRoutine, busy = run.busy,
                error = if (run.unsure) stringResource(Res.string.page_routine_unsure) else null,
            )
        }
    }
}

/** Lets the page open beside the chat put words in this chat's message box. */
@Composable
internal fun TakesPageQuotes(text: TextFieldState, quotes: SnapshotStateList<PageCitation>, focus: FocusRequester, onTooMany: () -> Unit) {
    val host = LocalPageHost.current ?: return
    val full by rememberUpdatedState(onTooMany)
    DisposableEffect(host, text, quotes) {
        val box = object : PageMessageBox {
            override fun quote(citation: PageCitation) {
                if (citation !in quotes) {
                    if (quotes.size >= MAX_CITES) return full()
                    quotes += citation
                }
                runCatching { focus.requestFocus() }
            }

            override fun reply(page: PageCitation, text: String) {
                if (quotes.none { it.pageId == page.pageId }) {
                    if (quotes.size >= MAX_CITES) return full()
                    quotes += page
                }
                typed.edit {
                    if (length > 0 && !asCharSequence().last().isWhitespace()) append("\n")
                    append(text)
                }
                runCatching { focus.requestFocus() }
            }

            private val typed = text
        }
        host.messageBox = box
        onDispose { if (host.messageBox === box) host.messageBox = null }
    }
}
