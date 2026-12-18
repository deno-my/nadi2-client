package com.nadi2.client.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import com.nadi2.client.ui.resources.chat_reaction_yours
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.thread.ReactionCount
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_reaction
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.pluralStringResource

/** The test tag of the row of reaction chips under a message. */
const val REACTIONS_TAG = "message-reactions"

/**
 * The reactions under a message: a small rounded chip for each emoji, in the order first sent,
 * with its count when it was sent more than once. On the person's side the row lines up on the right.
 * The person's own are lit. With [onReact] a chip is a button: it takes the person's emoji back,
 * or adds theirs to the others'.
 */
@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ReactionChips(reactions: List<ReactionCount>, end: Boolean, modifier: Modifier = Modifier, onReact: ((String) -> Unit)? = null) {
    if (reactions.isEmpty()) return
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type.caption
    FlowRow(
        modifier.padding(top = 4.dp).testTag(REACTIONS_TAG),
        horizontalArrangement = Arrangement.spacedBy(4.dp, if (end) androidx.compose.ui.Alignment.End else androidx.compose.ui.Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (reaction in reactions) {
            val spoken = pluralStringResource(Res.plurals.chat_reaction, reaction.count, reaction.emoji, reaction.count)
            val yours = stringResource(Res.string.chat_reaction_yours)
            Text(
                if (reaction.count > 1) "${reaction.emoji} ${reaction.count}" else reaction.emoji,
                Modifier
                    .clip(CircleShape)
                    .hairline(if (reaction.mine) colors.mutedForeground else colors.border, CircleShape)
                    .background(if (reaction.mine) colors.accent else colors.muted, CircleShape)
                    .then(if (onReact != null) Modifier.clickable(role = Role.Button) { onReact(reaction.emoji) } else Modifier)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .semantics {
                        contentDescription = spoken
                        if (reaction.mine) stateDescription = yours
                        if (onReact != null) selected = reaction.mine
                    },
                color = if (reaction.mine) colors.accentForeground else colors.foreground,
                style = type,
                maxLines = 1,
            )
        }
    }
}
