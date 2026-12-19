package com.nadi2.client.ui.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.BotTemplate
import com.nadi2.client.data.bots.TemplateBot
import com.nadi2.client.data.bots.TemplateProblem
import com.nadi2.client.data.routines.formatCron
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CloseButton
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.hairline
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.template_adds
import com.nadi2.client.ui.resources.template_after_create
import com.nadi2.client.ui.resources.template_changed
import com.nadi2.client.ui.resources.template_connected
import com.nadi2.client.ui.resources.template_create
import com.nadi2.client.ui.resources.template_create_failed
import com.nadi2.client.ui.resources.template_creating
import com.nadi2.client.ui.resources.template_instructions
import com.nadi2.client.ui.resources.template_made
import com.nadi2.client.ui.resources.template_not_connected
import com.nadi2.client.ui.resources.template_open
import com.nadi2.client.ui.resources.template_open_failed
import com.nadi2.client.ui.resources.template_routine_paused
import com.nadi2.client.ui.resources.template_skill
import com.nadi2.client.ui.resources.template_works_with
import com.nadi2.client.ui.resources.templates_title
import com.nadi2.client.ui.routines.cronLabels
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/**
 * One template on a phone: its icon, name and summary, Create bot (or Open, for a bot it made
 * before), the sample, what it adds and the apps it works with.
 */
@Composable
internal fun TemplateDetailPhone(viewModel: BotTemplatesViewModel, template: BotTemplate, openBot: suspend (TemplateBot) -> Boolean) {
    val state by viewModel.state.collectAsState()
    val colors = Nadi2Theme.colors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Nadi2Spacing.lg).navigationBarsPadding().padding(bottom = 12.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(top = Nadi2Spacing.xxs, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            TemplateTile(template, 56.dp)
            Text(template.name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title, textAlign = TextAlign.Center)
            Text(template.summary, color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(10.dp))
        TemplateAction(template, state.creating == template.id, Modifier.fillMaxWidth()) { viewModel.createOrOpen(template, openBot) }
        ActionNotes(template, state.problem, centred = true)
        Spacer(Modifier.height(14.dp))
        SampleGlimpse(template.sample, colors.card, RoundedCornerShape(Nadi2Radius.group), if (template.botId != null) 150.dp else 210.dp, PaddingFor.page)
        TemplateParts(template)
    }
}

/** One template in the computer's dialog: the sample on the left, the button and what it adds on the right. */
@Composable
internal fun TemplateDetailDialog(
    viewModel: BotTemplatesViewModel,
    template: BotTemplate,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    openBot: suspend (TemplateBot) -> Boolean,
) {
    val state by viewModel.state.collectAsState()
    val colors = Nadi2Theme.colors
    Column(Modifier.height(640.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, tint = colors.mutedForeground, iconSize = 17.dp, square = true)
            Text(stringResource(Res.string.templates_title), Modifier.weight(1f).padding(start = Nadi2Spacing.xs), color = colors.mutedForeground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
            CloseButton(onDismiss)
        }
        Row(Modifier.weight(1f).padding(start = 24.dp, end = 24.dp, top = Nadi2Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xl)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = Nadi2Spacing.xl)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
                    TemplateTile(template, 48.dp)
                    Column(Modifier.weight(1f)) {
                        Text(template.name, Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.title)
                        Text(template.summary, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                    }
                }
                Spacer(Modifier.height(Nadi2Spacing.lg))
                SampleGlimpse(template.sample, colors.muted, RoundedCornerShape(Nadi2Radius.inset), null, PaddingFor.page)
            }
            Column(Modifier.width(DetailSideWidth).verticalScroll(rememberScrollState()).padding(bottom = Nadi2Spacing.xl)) {
                TemplateAction(template, state.creating == template.id, Modifier.fillMaxWidth()) { viewModel.createOrOpen(template, openBot) }
                ActionNotes(template, state.problem, centred = false)
                TemplateParts(template)
            }
        }
    }
}

/** Create bot, "Creating…" while it waits, or Open for a bot the template made before. */
@Composable
private fun TemplateAction(template: BotTemplate, creating: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (template.botId != null) {
        Nadi2Button(stringResource(Res.string.template_open), onClick, modifier, variant = ButtonVariant.SECONDARY, icon = Nadi2Icons.ArrowUpRight)
    } else {
        Nadi2Button(
            stringResource(if (creating) Res.string.template_creating else Res.string.template_create),
            onClick, modifier, icon = Nadi2Icons.Plus, busy = creating,
        )
    }
}

/** Under the button: why it did not work, or that the bot exists already. */
@Composable
private fun ActionNotes(template: BotTemplate, problem: Pair<String, TemplateProblem>?, centred: Boolean) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    problem?.takeIf { it.first == template.id }?.second?.let { kind ->
        val text = stringResource(
            when (kind) {
                TemplateProblem.CHANGED -> Res.string.template_changed
                TemplateProblem.CREATE_FAILED -> Res.string.template_create_failed
                TemplateProblem.OPEN_FAILED -> Res.string.template_open_failed
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(6.dp, if (centred) Alignment.CenterHorizontally else Alignment.Start),
        ) {
            Nadi2Icon(Nadi2Icons.CircleAlert, 14.dp, colors.destructive, Modifier.padding(top = 2.dp))
            Text(text, color = colors.destructive, style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary)
        }
    }
    if (template.botId != null) {
        Text(
            stringResource(Res.string.template_made),
            Modifier.fillMaxWidth().padding(top = Nadi2Spacing.sm),
            color = colors.mutedForeground,
            style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary,
            textAlign = if (centred) TextAlign.Center else TextAlign.Start,
        )
    }
}

/** "Adds" and "Works with", and what happens after the create. */
@Composable
private fun TemplateParts(template: BotTemplate) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val labels = cronLabels()
    PartsLabel(stringResource(Res.string.template_adds))
    PartsGroup {
        AddsRow(Nadi2Icons.Bot, template.name, stringResource(Res.string.template_instructions), template.instructions)
        val skill = stringResource(Res.string.template_skill)
        template.skills.forEach {
            PartsDivider(inset = !desktop)
            AddsRow(Nadi2Icons.BookOpen, it.name, skill, it.body)
        }
        template.routines.forEach {
            PartsDivider(inset = !desktop)
            val schedule = it.crons.joinToString(", ") { cron -> formatCron(cron, labels) }
            AddsRow(Nadi2Icons.Repeat, it.name, stringResource(Res.string.template_routine_paused, schedule), it.prompt)
        }
    }
    if (template.apps.isNotEmpty()) {
        PartsLabel(stringResource(Res.string.template_works_with))
        PartsGroup {
            template.apps.forEachIndexed { index, app ->
                if (index > 0) PartsDivider(inset = false)
                AppRow(app)
            }
        }
    }
    Text(
        stringResource(Res.string.template_after_create),
        Modifier.padding(top = Nadi2Spacing.sm, start = if (desktop) 0.dp else Nadi2Spacing.xs),
        color = colors.mutedForeground,
        style = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary,
    )
}

@Composable
private fun PartsLabel(text: String) {
    val desktop = Nadi2Theme.isDesktop
    Text(
        text,
        Modifier.padding(start = if (desktop) 0.dp else Nadi2Spacing.xs, top = if (desktop) 14.dp else 20.dp, bottom = Nadi2Spacing.sm).semantics { heading() },
        color = Nadi2Theme.colors.mutedForeground,
        style = if (desktop) Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium) else Nadi2Theme.type.secondary,
    )
}

/** Filled on a phone, outlined on a computer, as the routine list is. */
@Composable
private fun PartsGroup(content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(if (desktop) Nadi2Radius.inset else Nadi2Radius.group)
    Column(Modifier.fillMaxWidth().clip(shape).then(if (desktop) Modifier.hairline(colors.cardOutline, shape) else Modifier.background(colors.card)), content = content)
}

@Composable
private fun PartsDivider(inset: Boolean) {
    val colors = Nadi2Theme.colors
    HorizontalDivider(Modifier.padding(start = if (inset) 52.dp else 0.dp), thickness = Nadi2Layout.hairline, color = if (Nadi2Theme.isDesktop) colors.cardOutline else colors.border)
}

/** A part the bot gets: its name and kind, opening to show what it says. */
@Composable
private fun AddsRow(icon: ImageVector, name: String, kind: String, text: String) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    var open by rememberSaveable(name, kind) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .heightIn(min = if (desktop) 40.dp else 64.dp)
                .padding(horizontal = Nadi2Spacing.lg, vertical = if (desktop) Nadi2Spacing.sm else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
        ) {
            Nadi2Icon(icon, if (desktop) 16.dp else 20.dp, colors.mutedForeground)
            if (desktop) {
                Text(
                    buildAnnotatedString {
                        append(name)
                        append(" ")
                        withStyle(SpanStyle(color = colors.mutedForeground)) { append(kind) }
                    },
                    Modifier.weight(1f),
                    color = colors.foreground,
                    style = type.control,
                )
            } else {
                Column(Modifier.weight(1f)) {
                    Text(name, color = colors.foreground, style = type.control)
                    Text(kind, color = colors.mutedForeground, style = type.secondary)
                }
            }
            Nadi2Icon(if (open) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, if (desktop) 13.dp else 15.dp, colors.faintForeground)
        }
        if (open) {
            Text(
                text,
                Modifier.fillMaxWidth().padding(start = if (desktop) 44.dp else 52.dp, end = Nadi2Spacing.lg, bottom = Nadi2Spacing.md),
                color = colors.mutedForeground,
                style = if (desktop) type.caption else type.secondary,
            )
        }
    }
}

/** An app the template works with, and whether the person has connected it. */
@Composable
private fun AppRow(app: BotTemplate.App) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val tile = if (desktop) 24.dp else 30.dp
    val small = if (desktop) Nadi2Theme.type.caption else Nadi2Theme.type.secondary
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (desktop) 40.dp else 52.dp).padding(horizontal = Nadi2Spacing.lg, vertical = if (desktop) Nadi2Spacing.sm else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Box(Modifier.size(tile).clip(RoundedCornerShape(if (desktop) 6.dp else 8.dp)).background(colors.secondary), contentAlignment = Alignment.Center) {
            Nadi2Icon(templateAppIcon(app.slug), if (desktop) 13.dp else 16.dp, colors.foreground)
        }
        Text(app.name, Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control)
        if (app.connected) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
                Nadi2Icon(Nadi2Icons.Check, if (desktop) 12.dp else 15.dp, colors.success)
                Text(stringResource(Res.string.template_connected), color = colors.success, style = small)
            }
        } else {
            Text(stringResource(Res.string.template_not_connected), color = colors.mutedForeground, style = small)
        }
    }
}
