package com.nadi2.client.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import com.nadi2.client.api.BytesUploadBody
import com.nadi2.client.data.thread.AttachmentFile
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_paste_as_file
import com.nadi2.client.ui.resources.chat_paste_inline
import com.nadi2.client.ui.resources.chat_paste_large
import com.nadi2.client.ui.theme.Nadi2Spacing
import org.jetbrains.compose.resources.stringResource

/** A paste longer than this can go as a file instead, as on the web. */
internal const val LARGE_PASTE_THRESHOLD = 4_000

private const val PASTED_FILE_NAME = "pasted-text.txt"

/** A long text just pasted, and the composer as it was before that. */
internal data class LargePaste(val text: String, val before: String, val selection: TextRange) {
    /** What was pasted, as the text file that goes in its place. */
    fun file(): AttachmentFile = AttachmentFile(PASTED_FILE_NAME, "text/plain", BytesUploadBody(text.encodeToByteArray()))

    fun takeBack(state: TextFieldState) = state.edit {
        replace(0, length, before)
        selection = this@LargePaste.selection
    }
}

/**
 * Tells [onChange] of each edit: a [LargePaste] when it put in more than [LARGE_PASTE_THRESHOLD]
 * characters at once, which only a paste does, and null for any other.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class LargePasteWatch(private val onChange: (LargePaste?) -> Unit) : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        if (changes.changeCount == 0) return
        val put = if (changes.changeCount == 1) changes.getRange(0) else TextRange.Zero
        onChange(
            if (put.length <= LARGE_PASTE_THRESHOLD) null
            else LargePaste(asCharSequence().substring(put.min, put.max), originalText.toString(), originalSelection),
        )
    }
}

/** Over the composer after a long paste: send it as a file, or leave it in the message. */
@Composable
internal fun LargePasteChoice(onAttach: () -> Unit, onKeep: () -> Unit) {
    val said = stringResource(Res.string.chat_paste_large)
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = said; liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
    ) {
        Nadi2Button(stringResource(Res.string.chat_paste_as_file), onAttach, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Nadi2Button(stringResource(Res.string.chat_paste_inline), onKeep, variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
    }
}
