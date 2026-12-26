package com.nadi2.client.ui.computers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.ChatFeature
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.botpc_label
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The bots' computers of this window; null outside the home. */
internal val LocalBotComputers = staticCompositionLocalOf<BotComputers?> { null }

/** The button by the name of a bot's chat that opens its computer beside the chat. A phone has it in the bot's profile. */
internal class ComputerFeature(private val computers: BotComputers) : ChatFeature {
    @Composable
    override fun chatActions(row: ChatRow): List<PlaceAction> {
        if (!computers.available || row.kind != ChatRow.Kind.BOT || !Nadi2Theme.isDesktop) return emptyList()
        val open = computers.open?.id == row.id
        return listOf(PlaceAction(stringResource(Res.string.botpc_label), Nadi2Icons.Monitor, selected = open) { if (open) computers.close() else computers.show(row) })
    }
}
