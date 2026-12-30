package com.nadi2.client.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.data.thread.ChatMember
import com.nadi2.client.data.thread.ComposerFilesState
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.ThreadStore
import com.nadi2.client.ui.attach.AttachmentPicker
import com.nadi2.client.ui.attach.clipboardAttachments
import com.nadi2.client.ui.attach.clipboardHoldsAttachments
import com.nadi2.client.ui.components.Composer
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.quotes.ANSWER_COUNTER_FROM
import com.nadi2.client.ui.quotes.ANSWER_LIMIT
import com.nadi2.client.ui.quotes.CiteTextField
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_composer_placeholder
import com.nadi2.client.ui.resources.page_box_whole
import com.nadi2.client.ui.speech.Dictation
import com.nadi2.client.ui.speech.DictationBar
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.contrastRatio
import com.nadi2.client.ui.theme.readableOn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * A chat's message box, and over it what waits to go out with the message: the quote, the skills
 * and the files.
 */
@Composable
internal fun ChatComposer(
    store: ThreadStore,
    state: ThreadState,
    header: ChatHeader,
    draft: ChatDraft,
    wide: Boolean,
    /** Return sends, instead of starting a new line. */
    enterSends: Boolean,
    attachments: AttachmentPicker,
    canAttach: Boolean,
    /** What `/` and `@` open over the box. */
    picker: ComposerPicker,
    focus: FocusRequester,
    onSend: () -> Unit,
    onDictate: (() -> Unit)?,
    onCall: (() -> Unit)?,
    dictation: Dictation?,
    model: @Composable () -> Unit,
    modelMenu: @Composable () -> Unit,
    onShowInChat: (messageId: String) -> Unit,
    /** The comment on a quoted passage is longer than the server takes. */
    onTooLong: () -> Unit,
    /** Shows a picture that waits in the box. */
    onOpenUnsent: (fileId: String) -> Unit,
) {
    val colors = Nadi2Theme.colors
    val scope = rememberCoroutineScope()
    val files = store.files
    val filesState by (files?.state ?: remember { MutableStateFlow(ComposerFilesState()) }).collectAsState()
    val filesLeft = filesState.limits.maxCount - filesState.files.size
    val pasteWatch = remember(draft, canAttach) { if (canAttach) LargePasteWatch { draft.largePaste = it } else null }
    val more = LocalChatPlace.current?.let { place -> place.features.flatMap { it.composerActions(place) } }.orEmpty()
    var attachMenuOpen by remember { mutableStateOf(false) }
    val picked = draft.apps.map { it.name }
    LaunchedEffect(draft) { draft.bots.follow() }
    val taggedBots = draft.bots.tags.map { it.bot }.distinct()
    val botColors = taggedBots.associate { it.botId to if (wide) mentionColor(it) else colors.link }
    WithComposerPicker(picker, Modifier.testTag(MESSAGE_BOX_TAG).keepsTouches().widthIn(max = if (wide) Nadi2Theme.dimens.threadMaxWidth else Dp.Unspecified)) { Composer(
        draft.text,
        placeholder = stringResource(Res.string.chat_composer_placeholder, header.title),
        onSend = onSend,
        field = { modifier ->
            CiteTextField(
                draft.text, draft.cites, stringResource(Res.string.chat_composer_placeholder, header.title), modifier,
                tint = quoteTint(header), onShowInChat = { onShowInChat(it.messageId) }, onTooLong = onTooLong,
                inputTransformation = pasteWatch,
                outputTransformation = if (picked.isEmpty() && taggedBots.isEmpty()) null else MentionColors(picked, colors.link, draft.bots, botColors),
                // The on-screen keyboard's return key sends.
                keyboardOptions = if (enterSends && !wide) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
                onKeyboardAction = if (enterSends && !wide) KeyboardActionHandler { onSend() } else null,
            )
        },
        beforeSend = { CommentCounter(draft) },
        modifier = Modifier
            .onPreviewKeyEvent { event ->
                when {
                    picker.press(event) -> true
                    // Shift+Return always starts a new line. Command sends when Return alone does not.
                    event.type == KeyEventType.KeyDown && event.key == Key.Enter && !event.isShiftPressed &&
                        (enterSends || (wide && (event.isMetaPressed || event.isCtrlPressed))) -> {
                        onSend()
                        true
                    }
                    // Paste attaches copied files or a copied picture; copied text pastes as usual.
                    canAttach && event.type == KeyEventType.KeyDown && event.key == Key.V &&
                        (event.isMetaPressed || event.isCtrlPressed) && clipboardHoldsAttachments() -> {
                        scope.launch { clipboardAttachments()?.takeIf { it.isNotEmpty() }?.let { files?.add(it) } }
                        true
                    }
                    else -> false
                }
            },
        onAttach = if (canAttach || more.isNotEmpty()) ({ attachMenuOpen = true }) else null,
        onDictate = onDictate,
        dictation = dictation?.takeIf { it.active }?.let { { DictationBar(it) } },
        onCall = onCall,
        streaming = state.working,
        onStop = { if (!state.stopping) scope.launch { store.stopReplies() } },
        hasFiles = filesState.files.isNotEmpty() || draft.skills.isNotEmpty() || draft.pages.any { it.passage != null },
        attachMenu = {
            AttachMenu(
                attachMenuOpen,
                if (canAttach) attachments.sources else emptyList(),
                filesState.limits,
                onPick = { source -> attachments.pick(source, filesLeft) },
                onDismiss = { attachMenuOpen = false },
                more = more,
            )
        },
        focus = focus,
        model = model,
        modelMenu = modelMenu,
        above = {
            ComposerSkills(draft.skills, onRemove = { draft.skills.remove(it) })
            draft.quote?.let { ComposerQuote(it.line(), it.picture, onRemove = { draft.quote = null }) }
            for (cited in draft.pages) ComposerQuote(cited.passage?.text ?: stringResource(Res.string.page_box_whole, cited.title), onRemove = { draft.pages.remove(cited) })
            draft.largePaste?.let { paste ->
                LargePasteChoice(
                    onAttach = {
                        val before = filesState.files.size
                        files?.add(listOf(paste.file()))
                        // Refused, the text stays and the note under this says why.
                        if (files != null && files.state.value.files.size > before) {
                            paste.takeBack(draft.text)
                            draft.largePaste = null
                        }
                        focus.requestFocus()
                    },
                    onKeep = {
                        draft.largePaste = null
                        focus.requestFocus()
                    },
                )
            }
            if (files != null) {
                ComposerFileChips(filesState.files, onRemove = files::remove, onRetry = files::retry, onOpen = onOpenUnsent)
                SkippedFilesNote(filesState.skipped, filesState.limits, onDismiss = files::dismissSkipped)
            }
        },
    ) }
}

/**
 * A picked bot's name is in the bot's colour on a computer. In dark mode it is as much lighter as the
 * box needs to be easy to read; in light mode one with no contrast with the page is in the text's colour.
 */
@Composable
private fun mentionColor(bot: ChatMember): Color {
    val colors = Nadi2Theme.colors
    if (isBotPhoto(bot.color)) return colors.link
    val own = botLook(bot.color, bot.botId, bot.logoAvatar).color
    if (colors.isDark) return readableOn(own, surface = colors.composerFill, fallback = colors.foreground)
    return own.takeIf { contrastRatio(it, colors.background) >= 1.8 } ?: colors.foreground
}

/** What marks a quoted passage in the composer: the bot's own colour, or the link colour in a group. */
@Composable
private fun quoteTint(header: ChatHeader): Color =
    if (header.group || header.botColor == null || isBotPhoto(header.botColor)) Nadi2Theme.colors.link else botLook(header.botColor, id = "").color

/** How much of the comment being typed on a quote is used, near its limit. */
@Composable
private fun CommentCounter(draft: ChatDraft) {
    val length by remember(draft) { derivedStateOf { draft.cites.spanAt(draft.text.text, draft.text.selection.max)?.answerLength ?: 0 } }
    if (length < ANSWER_COUNTER_FROM) return
    val colors = Nadi2Theme.colors
    Text("$length/$ANSWER_LIMIT", Modifier.padding(end = 6.dp), color = if (length >= ANSWER_LIMIT) colors.destructive else colors.mutedForeground, style = Nadi2Theme.type.caption)
}
