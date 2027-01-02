package com.nadi2.client.ui.spaces

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.organizations.MembersRefusal
import com.nadi2.client.data.spaces.InviteLink
import com.nadi2.client.data.spaces.InviteLinksApi
import com.nadi2.client.data.spaces.InvitePreview
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.FormButton
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.Spinner
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.resources.plan_join
import com.nadi2.client.ui.resources.spaces_join
import com.nadi2.client.ui.resources.spaces_join_accounts
import com.nadi2.client.ui.resources.spaces_join_gone
import com.nadi2.client.ui.resources.spaces_join_invited
import com.nadi2.client.ui.resources.spaces_join_private
import com.nadi2.client.ui.resources.spaces_join_sees
import com.nadi2.client.ui.resources.spaces_link_gone
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.joinRefusal
import com.nadi2.client.ui.joinText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Asks whether to take the invitation of [link]. [onJoined] opens the space, at once for someone already in it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JoinQuestion(api: InviteLinksApi, link: InviteLink, onJoined: (spaceId: String) -> Unit, onDismiss: () -> Unit) {
    // It stays while the person joins: closed, nobody would say how it ended, and the link could be taken twice.
    val joining = remember(link) { mutableStateOf(false) }
    val close = { if (!joining.value) onDismiss() }
    if (Nadi2Theme.isDesktop) Nadi2Dialog(close) {
        Box {
            DialogSurface(width = 384.dp) { JoinContent(api, link, joining, onJoined, onDismiss) }
            CloseButton(close, Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
    } else Nadi2BottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || !joining.value })) {
        Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp)) { JoinContent(api, link, joining, onJoined, onDismiss) }
    }
}

/** The server refused the invitation itself, which trying again does not change. */
private val Nadi2Error.isRefusal: Boolean get() = this is Nadi2Error.Http && status in 400..499 && code != MembersRefusal.JOIN_TRY_AGAIN

@Composable
private fun ColumnScope.JoinContent(api: InviteLinksApi, link: InviteLink, joining: MutableState<Boolean>, onJoined: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var preview by remember(link) { mutableStateOf<InvitePreview?>(null) }
    var problem by remember(link) { mutableStateOf<Nadi2Error?>(null) }
    var busy by joining
    var attempt by remember(link) { mutableIntStateOf(0) }
    LaunchedEffect(link, attempt) {
        problem = null
        when (val answer = api.preview(link)) {
            is Nadi2Result.Failure -> problem = answer.error
            is Nadi2Result.Success -> answer.value.alreadyIn?.let(onJoined) ?: run { preview = answer.value }
        }
    }
    val shown = preview
    val failed = problem
    val colors = Nadi2Theme.colors
    when {
        failed != null && (shown == null || failed.isRefusal) -> {
            val gone = (failed as? Nadi2Error.Http)?.status == 404
            Title(if (gone) stringResource(if (link is InviteLink.Space) Res.string.spaces_link_gone else Res.string.spaces_join_gone) else failed.joinText())
            Spacer(Modifier.height(20.dp))
            if (failed.isRefusal) FormButton(stringResource(Res.string.common_close), onDismiss) else FormButton(stringResource(Res.string.home_try_again), { attempt++ })
        }
        shown == null -> Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { Spinner() }
        else -> {
            Title(stringResource(Res.string.spaces_join, shown.name))
            if (shown.inviterName.isNotEmpty()) Text(
                stringResource(Res.string.spaces_join_invited, shown.inviterName), Modifier.fillMaxWidth().padding(top = 6.dp),
                color = colors.mutedForeground, style = Nadi2Theme.type.body, textAlign = TextAlign.Center,
            )
            if (link is InviteLink.Space) Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Rule(Nadi2Icons.Users, stringResource(Res.string.spaces_join_sees))
                Rule(Nadi2Icons.Lock, stringResource(Res.string.spaces_join_private))
                Rule(Nadi2Icons.KeyRound, stringResource(Res.string.spaces_join_accounts))
            }
            failed?.let { ErrorLine(it.joinText()) }
            Spacer(Modifier.height(22.dp))
            FormButton(stringResource(if (failed?.joinRefusal == MembersRefusal.JOIN_TRY_AGAIN) Res.string.home_try_again else Res.string.plan_join), press@{
                if (busy) return@press
                busy = true
                problem = null
                scope.launch {
                    when (val answer = api.accept(link)) {
                        is Nadi2Result.Success -> onJoined(answer.value)
                        is Nadi2Result.Failure -> problem = answer.error
                    }
                    busy = false
                }
            }, busy = busy)
        }
    }
}

@Composable
private fun Title(text: String) = Text(
    text, Modifier.fillMaxWidth().padding(top = 12.dp, start = 24.dp, end = 24.dp).semantics { heading() },
    color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.headline, textAlign = TextAlign.Center,
)

/** What joining a shared space means. */
@Composable
private fun Rule(icon: ImageVector, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Nadi2Icon(icon, 20.dp, Nadi2Theme.colors.mutedForeground)
    Text(text, Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
}
