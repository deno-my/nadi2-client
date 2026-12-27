package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.data.billing.CreditCalls
import com.nadi2.client.data.billing.CreditPage
import com.nadi2.client.data.billing.CreditRow
import com.nadi2.client.data.billing.CreditType
import com.nadi2.client.data.billing.PlanLimits
import com.nadi2.client.data.billing.PlanWindow
import com.nadi2.client.data.billing.Usage
import com.nadi2.client.data.billing.UsageBot
import com.nadi2.client.data.billing.UsageModel
import com.nadi2.client.data.billing.UsagePoint
import com.nadi2.client.data.billing.UsageRange
import com.nadi2.client.data.bots.ModelCatalog
import com.nadi2.client.data.bots.ModelChoice
import com.nadi2.client.data.bots.nameOf
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.ErrorLine
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Segment
import com.nadi2.client.ui.components.SegmentedControl
import com.nadi2.client.ui.components.SettingsSection
import com.nadi2.client.ui.components.SettingsTrailing
import com.nadi2.client.ui.files.LocalChatFiles
import com.nadi2.client.ui.files.rememberFileActions
import com.nadi2.client.ui.files.safeFileName
import com.nadi2.client.ui.files.saveNotice
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.billing_transactions
import com.nadi2.client.ui.resources.credit_3_months
import com.nadi2.client.ui.resources.credit_added
import com.nadi2.client.ui.resources.credit_all_types
import com.nadi2.client.ui.resources.credit_amount
import com.nadi2.client.ui.resources.credit_balance
import com.nadi2.client.ui.resources.credit_balance_note
import com.nadi2.client.ui.resources.credit_balance_now
import com.nadi2.client.ui.resources.credit_call_in
import com.nadi2.client.ui.resources.credit_call_out
import com.nadi2.client.ui.resources.credit_call_time
import com.nadi2.client.ui.resources.credit_calls_close
import com.nadi2.client.ui.resources.credit_calls_open
import com.nadi2.client.ui.resources.credit_calls_shown
import com.nadi2.client.ui.resources.credit_computers
import com.nadi2.client.ui.resources.credit_export
import com.nadi2.client.ui.resources.credit_export_cut
import com.nadi2.client.ui.resources.credit_export_failed
import com.nadi2.client.ui.resources.credit_forfeits
import com.nadi2.client.ui.resources.credit_last_month
import com.nadi2.client.ui.resources.credit_models
import com.nadi2.client.ui.resources.credit_more
import com.nadi2.client.ui.resources.credit_none
import com.nadi2.client.ui.resources.credit_range
import com.nadi2.client.ui.resources.credit_refunds
import com.nadi2.client.ui.resources.credit_started_by
import com.nadi2.client.ui.resources.credit_started_close
import com.nadi2.client.ui.resources.credit_started_open
import com.nadi2.client.ui.resources.credit_this_month
import com.nadi2.client.ui.resources.credit_top_ups
import com.nadi2.client.ui.resources.credit_type
import com.nadi2.client.ui.resources.credit_what
import com.nadi2.client.ui.resources.credit_when
import com.nadi2.client.ui.resources.home_search
import com.nadi2.client.ui.resources.provider_credit_left
import com.nadi2.client.ui.resources.rail_usage
import com.nadi2.client.ui.resources.usage_30_days
import com.nadi2.client.ui.resources.usage_7_days
import com.nadi2.client.ui.resources.usage_activity
import com.nadi2.client.ui.resources.usage_all_bots
import com.nadi2.client.ui.resources.usage_all_models
import com.nadi2.client.ui.resources.usage_all_time
import com.nadi2.client.ui.resources.usage_bot
import com.nadi2.client.ui.resources.usage_by_bot
import com.nadi2.client.ui.resources.usage_by_model
import com.nadi2.client.ui.resources.usage_cached
import com.nadi2.client.ui.resources.usage_calls
import com.nadi2.client.ui.resources.usage_cost
import com.nadi2.client.ui.resources.usage_credit
import com.nadi2.client.ui.resources.usage_days
import com.nadi2.client.ui.resources.usage_deleted_bot
import com.nadi2.client.ui.resources.usage_deleted_named
import com.nadi2.client.ui.resources.usage_grey_cost_day
import com.nadi2.client.ui.resources.usage_grey_cost_month
import com.nadi2.client.ui.resources.usage_grey_day
import com.nadi2.client.ui.resources.usage_grey_month
import com.nadi2.client.ui.resources.usage_hours
import com.nadi2.client.ui.resources.usage_in_out
import com.nadi2.client.ui.resources.usage_input
import com.nadi2.client.ui.resources.usage_minutes
import com.nadi2.client.ui.resources.usage_model
import com.nadi2.client.ui.resources.usage_month
import com.nadi2.client.ui.resources.usage_none
import com.nadi2.client.ui.resources.usage_output
import com.nadi2.client.ui.resources.usage_over_time
import com.nadi2.client.ui.resources.usage_percent
import com.nadi2.client.ui.resources.usage_plans
import com.nadi2.client.ui.resources.usage_point
import com.nadi2.client.ui.resources.usage_resets
import com.nadi2.client.ui.resources.usage_run_count
import com.nadi2.client.ui.resources.usage_runs
import com.nadi2.client.ui.resources.usage_session
import com.nadi2.client.ui.resources.usage_today
import com.nadi2.client.ui.resources.usage_tokens
import com.nadi2.client.ui.resources.usage_unavailable
import com.nadi2.client.ui.resources.usage_week
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant

private val UsagePage.title: StringResource get() = if (this == UsagePage.ACTIVITY) Res.string.usage_activity else Res.string.usage_credit

/** A computer's panel beside the Usage page: the activity, and the credit for those who may see it. */
@Composable
internal fun UsageSidebar(state: UsageUiState, onSelect: (UsagePage) -> Unit) {
    val title = stringResource(Res.string.rail_usage)
    val pages = UsagePage.entries.filter { it == UsagePage.ACTIVITY || it == state.page || state.balanceUsd != null }
    SectionsSidebar(title, title, pages.map { it to stringResource(it.title) }, state.page, onSelect)
}

/** A computer's Usage, in its panel. */
@Composable
internal fun UsageScreen(viewModel: UsageViewModel, state: UsageUiState) = DesktopSettingsPage(stringResource(state.page.title), Modifier) {
    if (state.page == UsagePage.ACTIVITY) ActivityContent(viewModel, state) else CreditContent(viewModel, state)
}

/** A phone's Usage page. */
@Composable
internal fun PhoneUsageContent(viewModel: UsageViewModel, state: UsageUiState) {
    val credit = stringResource(Res.string.usage_credit)
    val left = state.balanceUsd?.let { stringResource(Res.string.provider_credit_left, dollars(it)) }
    if (left != null) SettingsSection(null) {
        row(credit, trailing = SettingsTrailing.Custom {
            Text(left, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Nadi2Icon(Nadi2Icons.ChevronRight, 16.dp, Nadi2Theme.colors.faintForeground)
        }, onClick = { viewModel.open(UsagePage.CREDIT) })
    }
    ActivityContent(viewModel, state)
}

// ---------- Your activity ----------

@Composable
private fun ActivityContent(viewModel: UsageViewModel, state: UsageUiState) {
    val desktop = Nadi2Theme.isDesktop
    if (state.unavailable) return EmptyState(stringResource(Res.string.rail_usage), stringResource(Res.string.usage_unavailable), Modifier.fillMaxWidth().padding(vertical = 40.dp), icon = Nadi2Icons.ChartColumn)
    if (state.limits.isNotEmpty()) PlanCards(state.limits)
    ActivityFilters(viewModel, state)
    val usage = state.usage.takeUnless { state.usageStale }
    when {
        state.usageError != null -> RetryLine(state.usageError.userText(), viewModel::readUsage)
        usage == null -> Spinner()
        else -> {
            val totals = usage.totals
            val tokens = totals.totalTokens?.let { (if (desktop) grouped(it) else compact(it)) + if (totals.tokensPartial) "+" else "" }
            StatCards(
                listOf(
                    Stat(stringResource(Res.string.usage_runs), grouped(totals.runs.toLong())),
                    Stat(stringResource(Res.string.usage_tokens), tokens ?: NOTHING),
                    Stat(stringResource(Res.string.usage_cost), cost(totals.costUsd)),
                ),
            )
            if (usage.overTime.isNotEmpty()) OverTime(usage)
            if (desktop) ModelTable(usage, state.catalog) else PhoneBreakdown(usage, state.catalog)
        }
    }
}

@Composable
private fun PlanCards(limits: List<PlanLimits>) {
    val title = stringResource(Res.string.usage_plans)
    if (Nadi2Theme.isDesktop) {
        SettingsSection(title) {
            custom {
                Column(Modifier.padding(Nadi2Spacing.lg), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    for (pair in limits.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        for (plan in pair) PlanBars(plan, Modifier.weight(1f))
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            limits.forEachIndexed { index, plan -> SettingsSection(title.takeIf { index == 0 }) { custom { PlanBars(plan, Modifier.padding(Nadi2Spacing.lg)) } } }
        }
    }
}

@Composable
private fun PlanBars(plan: PlanLimits, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            Text(plan.name, color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
            Text(plan.label, Modifier.weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.secondary, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        for (pair in plan.windows.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            for (window in pair) WindowBar(window, Modifier.weight(1f))
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** "Session", "Weekly" or "Monthly". */
@Composable
internal fun PlanWindow.title(): String = stringResource(
    when (period) {
        "session" -> Res.string.usage_session
        "week" -> Res.string.usage_week
        else -> Res.string.usage_month
    },
)

@Composable
private fun WindowBar(window: PlanWindow, modifier: Modifier) {
    val colors = Nadi2Theme.colors
    val label = window.title()
    val share = (window.usedPercent / 100).coerceIn(0.0, 1.0).toFloat()
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text(label, Modifier.weight(1f), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
            Text(stringResource(Res.string.usage_percent, window.usedPercent.roundToInt()), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.SemiBold))
        }
        ShareBar(share, 4.dp, colors.border)
        window.resetsAt?.let { Text(stringResource(Res.string.usage_resets, timeLeft(it)), color = colors.mutedForeground, style = Nadi2Theme.type.caption) }
    }
}

/** A bar filled by [share], from 0 to 1. The text beside it says the same. */
@Composable
internal fun ShareBar(share: Float, height: Dp, track: Color, ink: Color = Nadi2Theme.colors.link) {
    val shape = RoundedCornerShape(height / 2)
    Box(Modifier.fillMaxWidth().height(height).clip(shape).background(track)) {
        Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().clip(shape).background(ink))
    }
}

/** "3d 4h", "2h 10m" or "25m" until [at]. */
@Composable
private fun timeLeft(at: Instant): String {
    val minutes = (at - Clock.System.now()).inWholeMinutes.coerceAtLeast(0)
    val hours = minutes / 60
    return when {
        hours >= 24 -> stringResource(Res.string.usage_days, hours / 24, hours % 24)
        hours > 0 -> stringResource(Res.string.usage_hours, hours, minutes % 60)
        else -> stringResource(Res.string.usage_minutes, minutes)
    }
}

@Composable
private fun ActivityFilters(viewModel: UsageViewModel, state: UsageUiState) {
    val filter = state.filter
    val models = state.usage?.modelOptions.orEmpty()
    val botOptions = listOf(SelectOption("", stringResource(Res.string.usage_all_bots))) + state.usage?.bots.orEmpty().map { SelectOption(it.id, it.label()) }
    val modelOptions = listOf(SelectOption("", stringResource(Res.string.usage_all_models))) + models.mapIndexed { index, model -> SelectOption("$index", listOf(model.name(state.catalog), model.providerName(state.catalog)).joinToString(", ")) }
    val chosenModel = models.indexOf(filter.model).takeIf { it >= 0 }?.toString().orEmpty()
    val bot = stringResource(Res.string.usage_bot)
    val model = stringResource(Res.string.usage_model)
    val onBot = { id: String -> viewModel.narrow(filter.copy(botId = id.ifEmpty { null })) }
    val onModel = { index: String -> viewModel.narrow(filter.copy(model = index.toIntOrNull()?.let(models::getOrNull))) }
    val ranges = listOf(
        Segment(UsageRange.TODAY, stringResource(Res.string.usage_today)), Segment(UsageRange.WEEK, stringResource(Res.string.usage_7_days)),
        Segment(UsageRange.MONTH, stringResource(Res.string.usage_30_days)), Segment(UsageRange.ALL, stringResource(Res.string.usage_all_time)),
    )
    if (Nadi2Theme.isDesktop) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
            LabelledFilter(bot) { FilterField(bot, botOptions, filter.botId.orEmpty(), onBot) }
            LabelledFilter(model) { FilterField(model, modelOptions, chosenModel, onModel) }
            Spacer(Modifier.weight(1f))
            SegmentedControl(ranges, filter.range, { viewModel.narrow(filter.copy(range = it)) }, Modifier.width(320.dp))
        }
    } else {
        Column {
            SectionLabel(stringResource(Res.string.usage_activity))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterCard(bot, botOptions, filter.botId.orEmpty(), onBot, Modifier.weight(1f))
                FilterCard(model, modelOptions, chosenModel, onModel, Modifier.weight(1f))
            }
            SegmentedControl(ranges, filter.range, { viewModel.narrow(filter.copy(range = it)) }, Modifier.fillMaxWidth().padding(top = 10.dp))
        }
    }
}

/** A phone section's label over cards of their own. */
@Composable
private fun SectionLabel(text: String) = Text(text, Modifier.padding(start = Nadi2Spacing.lg, bottom = 6.dp), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)

@Composable
private fun LabelledFilter(label: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(label, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
    content()
}

/** A computer's filter, as wide as its choice. */
@Composable
private fun FilterField(label: String, options: List<SelectOption>, value: String, onSelect: (String) -> Unit) =
    SelectField(label, options, value, onSelect, Modifier.widthIn(max = 220.dp).width(IntrinsicSize.Max), search = stringResource(Res.string.home_search))

/** A phone's filter: a card with what it narrows and the choice. */
@Composable
private fun FilterCard(label: String, options: List<SelectOption>, value: String, onSelect: (String) -> Unit, modifier: Modifier) =
    PhoneFilter(label, options, value, onSelect, modifier, RoundedCornerShape(Nadi2Radius.group)) { shown ->
        val colors = Nadi2Theme.colors
        Row(Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.lg, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, color = colors.mutedForeground, style = Nadi2Theme.type.caption)
                Text(shown, color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Nadi2Icon(Nadi2Icons.ChevronsUpDown, 16.dp, colors.mutedForeground)
        }
    }

/** A smaller one, for three in a row: only the choice. */
@Composable
private fun FilterPill(label: String, options: List<SelectOption>, value: String, onSelect: (String) -> Unit, modifier: Modifier) =
    PhoneFilter(label, options, value, onSelect, modifier, RoundedCornerShape(12.dp)) { shown ->
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Text(shown, Modifier.weight(1f, fill = false), color = Nadi2Theme.colors.foreground, style = sized(14, 18).copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Nadi2Icon(Nadi2Icons.ChevronDown, 14.dp, Nadi2Theme.colors.mutedForeground)
        }
    }

@Composable
private fun PhoneFilter(label: String, options: List<SelectOption>, value: String, onSelect: (String) -> Unit, modifier: Modifier, shape: Shape, face: @Composable (shown: String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val query = rememberTextFieldState()
    val shown = options.firstOrNull { it.value == value }?.label.orEmpty()
    Box(modifier) {
        Box(
            Modifier.fillMaxWidth().clip(shape).background(Nadi2Theme.colors.card)
                .clickable(role = Role.DropdownList) {
                    query.clearText()
                    open = true
                }
                .clearAndSetSemantics {
                    contentDescription = label
                    stateDescription = shown
                },
        ) { face(shown) }
        SelectMenu(open, query, options, value, onSelect, onClose = { open = false }, search = stringResource(Res.string.home_search))
    }
}

private class Stat(val label: String, val value: String, val ink: Color? = null)

@Composable
private fun StatCards(stats: List<Stat>) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    for (stat in stats) SettingsSection(null, Modifier.weight(1f)) {
        custom {
            Column(Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = if (Nadi2Theme.isDesktop) 14.dp else 12.dp, vertical = 12.dp)) {
                Text(stat.label, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
                Text(stat.value, color = stat.ink ?: Nadi2Theme.colors.foreground, style = sized(18, 25).copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** What the chart draws. */
private enum class UsageMeasure(val label: StringResource) {
    RUNS(Res.string.usage_runs),
    TOKENS(Res.string.usage_tokens),
    COST(Res.string.usage_cost),
    ;

    /** Null when it is not known. */
    fun of(point: UsagePoint): Double? = when (this) {
        RUNS -> point.runs?.toDouble()
        TOKENS -> point.totalTokens?.toDouble()
        COST -> point.costUsd
    }
}

@Composable
private fun OverTime(usage: Usage) {
    val colors = Nadi2Theme.colors
    val points = usage.overTime
    val measures = UsageMeasure.entries.filter { it != UsageMeasure.RUNS || points.all { point -> point.runs != null } }
    var chosen by rememberSaveable { mutableStateOf(UsageMeasure.TOKENS) }
    val measure = chosen.takeIf { it in measures } ?: UsageMeasure.TOKENS
    val most = points.maxOf { measure.of(it) ?: 0.0 }
    val labels = chatTimeLabels()
    fun day(date: String) = runCatching { LocalDate.parse(date) }.getOrNull()?.let { labels.date(it, withYear = usage.overTimeUnit == "month") }.orEmpty()
    // Hovered with a pointer, or tapped, which also closes it.
    var shown by remember(points) { mutableStateOf<Int?>(null) }
    // With few bars each has its date; more would not fit.
    val every = points.size <= 8
    val month = usage.overTimeUnit == "month"
    val grey = when {
        points.none { measure.of(it) == null } -> null
        measure == UsageMeasure.COST -> stringResource(if (month) Res.string.usage_grey_cost_month else Res.string.usage_grey_cost_day)
        else -> stringResource(if (month) Res.string.usage_grey_month else Res.string.usage_grey_day)
    }
    SettingsSection(null, footer = grey) {
        custom {
            Column(Modifier.fillMaxWidth().padding(Nadi2Spacing.lg)) {
                val title = @Composable { modifier: Modifier -> Text(stringResource(Res.string.usage_over_time), modifier, color = colors.mutedForeground, style = Nadi2Theme.type.secondary) }
                val choice = @Composable { modifier: Modifier -> SegmentedControl(measures.map { Segment(it, stringResource(it.label)) }, measure, { chosen = it }, modifier) }
                if (Nadi2Theme.isDesktop) Row(verticalAlignment = Alignment.CenterVertically) {
                    title(Modifier.weight(1f))
                    choice(Modifier.width(80.dp * measures.size))
                } else {
                    title(Modifier)
                    choice(Modifier.fillMaxWidth().padding(top = 10.dp))
                }
                // The gap holds the words over a bar, which would cover the switch.
                Row(Modifier.fillMaxWidth().padding(top = 40.dp).height(96.dp), horizontalArrangement = Arrangement.spacedBy(if (every) 8.dp else 2.dp)) {
                    points.forEachIndexed { index, point ->
                        val used = stringResource(Res.string.usage_point, day(point.date), count(point.totalTokens), cost(point.costUsd))
                        val label = point.runs?.let { "$used, " + pluralStringResource(Res.plurals.usage_run_count, it, it) } ?: used
                        UsageBar(measure.of(point), most, label, shown == index, Modifier.weight(1f), onHover = { over -> if (over) shown = index else if (shown == index) shown = null }) { shown = index.takeIf { shown != index } }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics {}, horizontalArrangement = if (every) Arrangement.spacedBy(8.dp) else Arrangement.SpaceBetween) {
                    for (point in if (every) points else listOf(points.first(), points.last())) {
                        Text(day(point.date), if (every) Modifier.weight(1f) else Modifier, color = colors.mutedForeground, style = Nadi2Theme.type.caption, textAlign = if (every) TextAlign.Center else TextAlign.Start, maxLines = if (every) 2 else 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** One day's or month's bar, grey and full when what was [used] is not known. Its whole height answers the pointer, as a short bar would be hard to hit. */
@Composable
private fun UsageBar(used: Double?, most: Double, label: String, shown: Boolean, modifier: Modifier, onHover: (Boolean) -> Unit, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val hover by rememberUpdatedState(onHover)
    var before by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) {
        // Not on the first look, which would close what a tap opened.
        if (hovered != before) hover(hovered)
        before = hovered
    }
    Box(
        modifier.fillMaxHeight().hoverable(source).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val share = when {
            used == null -> 1f
            most > 0 && used > 0 -> (used / most).toFloat().coerceAtLeast(0.04f)
            // A day without use keeps a faint mark.
            else -> 0.02f
        }
        val ink = if (used == null) colors.mutedForeground.copy(alpha = 0.25f) else colors.foreground.copy(alpha = if (used == 0.0) 0.15f else if (shown) 1f else 0.68f)
        Box(Modifier.fillMaxWidth().fillMaxHeight(share).clip(RoundedCornerShape(3.dp)).background(ink))
        if (shown) BarTip(label)
    }
}

/** The bar's numbers over it, kept inside the window. It takes no pointer, so the bar stays hovered. */
@Composable
private fun BarTip(text: String) = Popup(popupPositionProvider = remember { OverBar }, properties = PopupProperties(focusable = false, clippingEnabled = false)) {
    Text(
        text, Modifier.clip(RoundedCornerShape(8.dp)).background(Nadi2Theme.colors.foreground).padding(horizontal = 10.dp, vertical = 6.dp).clearAndSetSemantics {},
        color = Nadi2Theme.colors.background, style = Nadi2Theme.type.secondary, maxLines = 1,
    )
}

private object OverBar : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(
        (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        (anchorBounds.top - popupContentSize.height - 4).coerceAtLeast(0),
    )
}

@Composable
private fun ModelTable(usage: Usage, catalog: ModelCatalog?) {
    val muted = Nadi2Theme.colors.mutedForeground
    val none = stringResource(Res.string.usage_none)
    SettingsSection(null) {
        if (usage.models.isEmpty()) return@SettingsSection custom { TableRow { Cell(none, weight = 1f, ink = muted) } }
        custom {
            TableRow {
                Cell(stringResource(Res.string.usage_model), weight = 1f, ink = muted, strong = true)
                Cell(stringResource(Res.string.usage_calls), width = 56.dp, end = true, ink = muted, strong = true)
                Cell(stringResource(Res.string.usage_input), width = 92.dp, end = true, ink = muted, strong = true)
                Cell(stringResource(Res.string.usage_cached), width = 92.dp, end = true, ink = muted, strong = true)
                Cell(stringResource(Res.string.usage_output), width = 76.dp, end = true, ink = muted, strong = true)
                Cell(stringResource(Res.string.usage_cost), width = 68.dp, end = true, ink = muted, strong = true)
            }
        }
        for (row in usage.models) custom {
            TableRow {
                Text(
                    buildAnnotatedString {
                        append(row.id.name(catalog))
                        withStyle(SpanStyle(color = muted)) { append(" " + row.id.providerName(catalog)) }
                    },
                    Modifier.weight(1f), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Cell(grouped(row.modelCalls.toLong()), width = 56.dp, end = true)
                Cell(count(row.inputTokens), width = 92.dp, end = true)
                Cell(count(row.cachedTokens), width = 92.dp, end = true)
                Cell(count(row.outputTokens), width = 76.dp, end = true)
                Cell(cost(row.costUsd), width = 68.dp, end = true)
            }
        }
    }
}

@Composable
private fun PhoneBreakdown(usage: Usage, catalog: ModelCatalog?) {
    var byBot by remember { mutableStateOf(false) }
    val muted = Nadi2Theme.colors.mutedForeground
    val none = stringResource(Res.string.usage_none)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SegmentedControl(listOf(Segment(false, stringResource(Res.string.usage_by_model)), Segment(true, stringResource(Res.string.usage_by_bot))), byBot, { byBot = it }, Modifier.fillMaxWidth())
        val bots = usage.bots.filter { it.runs > 0 }.map { Triple(it.label(), pluralStringResource(Res.plurals.usage_run_count, it.runs, it.runs), cost(it.costUsd)) }
        val models = usage.models.map { Triple(it.id.name(catalog), stringResource(Res.string.usage_in_out, count(it.inputTokens), count(it.cachedTokens), count(it.outputTokens)), cost(it.costUsd)) }
        SettingsSection(null) {
            if ((if (byBot) bots else models).isEmpty()) row(none, titleColor = muted)
            else if (byBot) for ((name, detail, cost) in bots) row(name, subtitle = detail, trailing = SettingsTrailing.Value(cost))
            else models.forEachIndexed { index, (name, detail, cost) ->
                val id = usage.models[index].id
                row(name, subtitle = detail, trailing = SettingsTrailing.Value(cost), leading = { ModelTile((catalog ?: ModelCatalog.EMPTY).choiceOf(id.provider, id.model), 32.dp) })
            }
        }
    }
}

@Composable
private fun UsageBot.label(): String = when {
    !deleted -> name.orEmpty()
    name != null -> stringResource(Res.string.usage_deleted_named, name.orEmpty())
    else -> stringResource(Res.string.usage_deleted_bot)
}

/** The model as the picker names it; one no longer listed is named from its id. */
private fun UsageModel.name(catalog: ModelCatalog?): String = (catalog ?: ModelCatalog.EMPTY).nameOf(provider, model)

private fun UsageModel.providerName(catalog: ModelCatalog?): String =
    if (hosted) ModelCatalog.CREDIT_NAME else (catalog?.find(provider, model)?.takeUnless { it.credit } ?: ModelChoice(provider, model, model, recommended = false)).providerName

/** What stands for a number that is not known. */
private const val NOTHING = "-"

private fun count(value: Long?): String = value?.let(::grouped) ?: NOTHING

private fun cost(usd: Double?): String = usd?.let { if (it > 0 && it < 0.01) "<$0.01" else "$" + dollars(it) } ?: NOTHING

/** "3,626,200". */
internal fun grouped(value: Long): String = value.toString().reversed().chunked(3).joinToString(",").reversed()

/** "3.6M" for 3,626,200 and "905K" for 905,200. */
internal fun compact(value: Long): String {
    fun tenths(unit: Long) = (value * 10 / unit).let { if (it >= 1000 || it % 10 == 0L) "${it / 10}" else "${it / 10}.${it % 10}" }
    return when {
        value >= 1_000_000_000 -> tenths(1_000_000_000) + "B"
        value >= 1_000_000 -> tenths(1_000_000) + "M"
        value >= 1_000 -> tenths(1_000) + "K"
        else -> "$value"
    }
}

// ---------- Credit usage ----------

private val CreditRange.label: StringResource
    get() = when (this) {
        CreditRange.THIS_MONTH -> Res.string.credit_this_month
        CreditRange.LAST_MONTH -> Res.string.credit_last_month
        CreditRange.LAST_3_MONTHS -> Res.string.credit_3_months
    }

private val CreditType.label: StringResource
    get() = when (this) {
        CreditType.TOP_UP -> Res.string.credit_top_ups
        CreditType.REFUND -> Res.string.credit_refunds
        CreditType.FORFEIT -> Res.string.credit_forfeits
        CreditType.COMPUTER -> Res.string.credit_computers
        CreditType.MODEL -> Res.string.credit_models
    }

@Composable
internal fun CreditContent(viewModel: UsageViewModel, state: UsageUiState) {
    val desktop = Nadi2Theme.isDesktop
    val notice = exportFile(viewModel, state)
    if (desktop) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            CreditFilters(viewModel, state) { label, options, value, onSelect -> FilterField(label, options, value, onSelect) }
            Spacer(Modifier.weight(1f))
            Nadi2Button(stringResource(Res.string.credit_export), viewModel::exportCredit, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, busy = state.exporting)
        }
        ExportNotice(state, notice)
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            CreditFilters(viewModel, state) { label, options, value, onSelect -> FilterPill(label, options, value, onSelect, Modifier.weight(1f)) }
        }
    }
    val page = state.credit.takeUnless { state.creditStale }
    when {
        page == null && state.creditError != null -> RetryLine(state.creditError.userText(), viewModel::readCredit)
        page == null -> Spinner()
        desktop -> {
            DesktopCreditPage(viewModel, state, page)
            MoreCredit(viewModel, state, page)
        }
        else -> {
            PhoneCreditPage(viewModel, state, page)
            val export = stringResource(Res.string.credit_export)
            val link = Nadi2Theme.colors.link
            SettingsSection(null) { row(export, titleColor = link, trailing = SettingsTrailing.Custom { Nadi2Icon(Nadi2Icons.Share, 20.dp, link) }, onClick = viewModel::exportCredit) }
            ExportNotice(state, notice)
        }
    }
}

/** What went wrong under the list, and the way to its next page. */
@Composable
private fun MoreCredit(viewModel: UsageViewModel, state: UsageUiState, page: CreditPage) {
    val desktop = Nadi2Theme.isDesktop
    state.creditError?.let { ErrorLine(it.userText()) }
    if (page.nextCursor != null) Nadi2Button(stringResource(Res.string.credit_more), viewModel::loadMore, if (desktop) Modifier else Modifier.fillMaxWidth(), variant = ButtonVariant.SECONDARY, size = if (desktop) ButtonSize.SMALL else ButtonSize.DEFAULT, busy = state.loadingMore)
}

/** The dates, the bot and the type, each drawn by [filter]. */
@Composable
private fun CreditFilters(viewModel: UsageViewModel, state: UsageUiState, filter: @Composable (label: String, options: List<SelectOption>, value: String, onSelect: (String) -> Unit) -> Unit) {
    val ranges = CreditRange.entries.map { SelectOption(it.name, stringResource(it.label)) }
    // The chosen bot stays in the list when it used nothing in these dates.
    val spenders = state.credit?.byBot.orEmpty().filter { it.botId != null }
    val bots = listOf(SelectOption("", stringResource(Res.string.usage_all_bots))) + spenders.map { SelectOption(it.botId.orEmpty(), creditBotName(it.botId, it.botName)) } +
        listOfNotNull(state.botId?.takeIf { id -> spenders.none { it.botId == id } }?.let { SelectOption(it, creditBotName(it, state.credit?.rows?.firstOrNull { row -> row.botId == it }?.botName)) })
    val types = listOf(SelectOption("", stringResource(Res.string.credit_all_types))) + CreditType.entries.map { SelectOption(it.wire, stringResource(it.label)) }
    filter(stringResource(Res.string.credit_range), ranges, state.range.name) { viewModel.narrowCredit(range = CreditRange.valueOf(it)) }
    filter(stringResource(Res.string.usage_bot), bots, state.botId.orEmpty()) { viewModel.narrowCredit(botId = it.ifEmpty { null }) }
    filter(stringResource(Res.string.credit_type), types, state.type?.wire.orEmpty()) { wire -> viewModel.narrowCredit(type = CreditType.entries.firstOrNull { it.wire == wire }) }
}

@Composable
private fun creditStats(page: CreditPage): List<Stat> = listOf(
    Stat(stringResource(Res.string.credit_added), creditMoney(page.totals.addedMicros), creditInk(page.totals.addedMicros)),
    Stat(stringResource(Res.string.credit_computers), creditMoney(page.totals.computersMicros)),
    Stat(stringResource(Res.string.credit_models), creditMoney(page.totals.modelsMicros)),
    Stat(stringResource(Res.string.credit_balance_now), creditMoney(page.balanceMicros, signed = false)),
)

@Composable
private fun DesktopCreditPage(viewModel: UsageViewModel, state: UsageUiState, page: CreditPage) {
    val colors = Nadi2Theme.colors
    val muted = colors.mutedForeground
    StatCards(creditStats(page))
    val none = stringResource(Res.string.credit_none)
    SettingsSection(null) {
        custom {
            TableRow {
                Cell(stringResource(Res.string.credit_when), width = WhenWidth, ink = muted, strong = true)
                Cell(stringResource(Res.string.credit_what), weight = 1f, ink = muted, strong = true)
                Cell(stringResource(Res.string.usage_bot), width = 130.dp, ink = muted, strong = true)
                Cell(stringResource(Res.string.credit_amount), width = 80.dp, end = true, ink = muted, strong = true)
                Cell(stringResource(Res.string.credit_balance), width = 80.dp, end = true, ink = muted, strong = true)
            }
        }
        val rows = page.live + page.rows
        if (rows.isEmpty()) custom { TableRow { Cell(none, weight = 1f, ink = muted) } }
        for (row in rows) custom { DesktopCreditRow(row, page.balanceAfter(row), state.catalog, row.key in state.calls, state.calls[row.key]) { viewModel.toggle(row) } }
    }
    val spenders = page.byBot.filter { it.spentMicros != 0L }
    if (spenders.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.usage_by_bot), color = colors.foreground, style = Nadi2Theme.type.secondary.copy(fontWeight = FontWeight.Medium))
        for (bot in spenders) Text("${creditBotName(bot.botId, bot.botName)} ${creditMoney(abs(bot.spentMicros), signed = false)}", color = muted, style = Nadi2Theme.type.secondary)
    }
}

/** What was left after [row]. One still running stands at the balance now. */
private fun CreditPage.balanceAfter(row: CreditRow): Long? = if (row.live) balanceMicros else row.balanceAfterMicros

@Composable
private fun DesktopCreditRow(row: CreditRow, balance: Long?, catalog: ModelCatalog?, open: Boolean, calls: CreditCalls?, onToggle: () -> Unit) {
    val toggle = stringResource(
        if (row.teamComputer) (if (open) Res.string.credit_started_close else Res.string.credit_started_open)
        else if (open) Res.string.credit_calls_close else Res.string.credit_calls_open,
    )
    Column {
        TableRow(if (row.opens) Modifier.clickable(onClickLabel = toggle, role = Role.Button, onClick = onToggle) else Modifier) {
            Cell(row.whenText(), width = WhenWidth)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (row.live) LiveMark()
                Cell(listOfNotNull(row.title(catalog), row.callCount()).joinToString(", "))
                if (row.opens) Nadi2Icon(if (open) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, 14.dp, Nadi2Theme.colors.mutedForeground)
            }
            Cell(row.owner().orEmpty(), width = 130.dp)
            Cell(creditMoney(row.amountMicros), width = 80.dp, end = true, ink = creditInk(row.amountMicros))
            Cell(balance?.let { creditMoney(it, signed = false) }.orEmpty(), width = 80.dp, end = true, ink = Nadi2Theme.colors.mutedForeground)
        }
        if (open) Behind(row, calls)
    }
}

/** What an open row shows: the calls behind model use, or who started the computer the bots share. */
@Composable
private fun Behind(row: CreditRow, calls: CreditCalls?) {
    if (row.kind == "model" && calls == null) return Spinner()
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val style = Nadi2Theme.type.caption
    Column(
        Modifier.fillMaxWidth().background(colors.secondary).padding(start = if (desktop) 146.dp else Nadi2Spacing.lg, end = if (desktop) 14.dp else Nadi2Spacing.lg, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (calls == null) return@Column Text(stringResource(Res.string.credit_started_by, creditBotName(row.botId, row.botName)), color = colors.mutedForeground, style = style)
        CallLine(stringResource(Res.string.credit_call_time), stringResource(Res.string.credit_call_in), stringResource(Res.string.credit_call_out), stringResource(Res.string.usage_cost), colors.mutedForeground)
        for (call in calls.calls) CallLine(call.at.clock(), count(call.inputTokens), count(call.outputTokens), callCost(call.amountMicros), colors.foreground)
        if (calls.total > calls.calls.size) Text(stringResource(Res.string.credit_calls_shown, calls.calls.size, calls.total), color = colors.mutedForeground, style = style)
    }
}

@Composable
private fun CallLine(time: String, tokensIn: String, tokensOut: String, cost: String, ink: Color) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md)) {
    val style = Nadi2Theme.type.caption
    Text(time, Modifier.weight(0.8f), color = ink, style = style, maxLines = 1)
    for (number in listOf(tokensIn, tokensOut, cost)) Text(number, Modifier.weight(1f), color = ink, style = style, textAlign = TextAlign.End, maxLines = 1)
}

@Composable
private fun PhoneCreditPage(viewModel: UsageViewModel, state: UsageUiState, page: CreditPage) {
    val stats = creditStats(page)
    val none = stringResource(Res.string.credit_none)
    val muted = Nadi2Theme.colors.mutedForeground
    val spenders = page.byBot.filter { it.spentMicros != 0L }.map { creditBotName(it.botId, it.botName) to creditMoney(abs(it.spentMicros), signed = false) }
    if (spenders.isNotEmpty()) SettingsSection(stringResource(Res.string.usage_by_bot)) { for ((name, spent) in spenders) row(name, trailing = SettingsTrailing.Value(spent)) }
    val rows = page.live + page.rows
    SettingsSection(stringResource(Res.string.billing_transactions), footer = if (rows.isEmpty()) null else stringResource(Res.string.credit_balance_note)) {
        if (rows.isEmpty()) row(none, titleColor = muted)
        for (row in rows) creditRow(
            row, state.catalog, page.balanceAfter(row), withBalance = true,
            onClick = if (row.opens) ({ viewModel.toggle(row) }) else null,
            under = if (row.key in state.calls) ({ Behind(row, state.calls[row.key]) }) else null,
        )
    }
    MoreCredit(viewModel, state, page)
    SettingsSection(stringResource(state.range.label)) { for (stat in stats) row(stat.label, trailing = amount(stat.value, stat.ink)) }
}

@Composable
private fun ExportNotice(state: UsageUiState, notice: String?) {
    if (state.exportError != null) ErrorLine(state.exportError.userText())
    else if (notice != null) Text(notice, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary)
}

/** Hands over the file once it is ready, to a phone's share sheet or a computer's save dialog, and says how that went. */
@Composable
private fun exportFile(viewModel: UsageViewModel, state: UsageUiState): String? {
    val files = LocalChatFiles.current
    val actions = rememberFileActions()
    val scope = rememberCoroutineScope()
    val failed = stringResource(Res.string.credit_export_failed)
    val cut = stringResource(Res.string.credit_export_cut)
    val shares = !Nadi2Theme.isDesktop && actions.canShare
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.export) {
        val file = state.export ?: return@LaunchedEffect
        val name = safeFileName(file.filename, "credit-usage.csv")
        val path = files?.cache?.store("export-credit", file.csv.encodeToByteArray())
        notice = if (path == null) failed else cut.takeIf { file.truncated }
        if (path != null) {
            if (shares) actions.share(path, name, anchor = null)
            else actions.save(path, name, picture = false) { result -> scope.launch { notice = listOfNotNull(saveNotice(result, name), cut.takeIf { file.truncated }).joinToString(" ").ifEmpty { null } } }
        }
        viewModel.exported()
    }
    return notice
}
