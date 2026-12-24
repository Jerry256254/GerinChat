package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.account.AccountCalendarEvent
import cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventInput
import cz.kuclab.hertzchat.network.agent.account.isValidCalendarEventInput
import cz.kuclab.hertzchat.ui.common.AppCard
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSwitch
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun CalendarAgendaFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountCalendarEvents.collectAsState()
    val month by viewModel.agendaMonth.collectAsState()
    var editorTarget by remember { mutableStateOf<CalendarEditorTarget?>(null) }
    var pendingDelete by remember { mutableStateOf<AccountCalendarEvent?>(null) }
    val events = state.data?.events.orEmpty()

    FeaturePage(
        title = stringResource(R.string.gerin_profile_open_calendar),
        subtitle = stringResource(R.string.gerin_calendar_agenda_subtitle),
        onBack = onBack,
        busy = state.busy,
        errorCode = state.errorCode,
        noticeCode = noticeCode,
    ) {
        item(key = "month") {
            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(HertzDimensions.GridMedium),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
                ) {
                    IconButton(
                        onClick = { viewModel.changeAgendaMonth(month.minusMonths(1)) },
                        enabled = !state.busy,
                    ) {
                        Icon(HertzIcons.ChevronLeft, contentDescription = stringResource(R.string.gerin_calendar_previous_month))
                    }
                    Text(
                        text = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.getDefault())),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { viewModel.changeAgendaMonth(month.plusMonths(1)) },
                        enabled = !state.busy,
                    ) {
                        Icon(HertzIcons.ChevronRight, contentDescription = stringResource(R.string.gerin_calendar_next_month))
                    }
                }
            }
        }
        item(key = "today") {
            GlassTextButton(
                text = stringResource(R.string.gerin_calendar_today),
                onClick = { viewModel.changeAgendaMonth(YearMonth.now()) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "add") {
            GlassPillButton(
                text = stringResource(R.string.gerin_calendar_add_event),
                icon = HertzIcons.Plus,
                onClick = {
                    editorTarget = CalendarEditorTarget(
                        event = null,
                        date = if (month == YearMonth.now()) {
                            LocalDate.now().toString()
                        } else {
                            month.atDay(1).toString()
                        },
                    )
                },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (events.isEmpty() && !state.busy) {
            item(key = "empty") {
                FeatureEmpty(stringResource(R.string.gerin_calendar_empty_month))
            }
        }
        items(events, key = { event -> event.id }) { event ->
            CalendarEventCard(
                event = event,
                busy = state.busy,
                onEdit = { editorTarget = CalendarEditorTarget(event, event.date) },
                onToggleDone = {
                    viewModel.updateCalendarEvent(event, event.toInput(done = !event.done))
                },
                onDelete = { pendingDelete = event },
            )
        }
    }

    val target = editorTarget
    if (target != null) {
        CalendarEventEditorDialog(
            target = target,
            busy = state.busy,
            onDismiss = { editorTarget = null },
            onCreate = { input ->
                viewModel.createCalendarEvent(input) { saved ->
                    if (saved) editorTarget = null
                }
            },
            onUpdate = { event, input ->
                viewModel.updateCalendarEvent(event, input) { saved ->
                    if (saved || viewModel.noticeCode.value == "CALENDAR_CONFLICT") {
                        // Never retry an editor holding a stale revision.
                        editorTarget = null
                    }
                }
            },
        )
    }
    val delete = pendingDelete
    if (delete != null) {
        HertzAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.gerin_calendar_delete_title)) },
            text = { Text(stringResource(R.string.gerin_calendar_delete_body, delete.title)) },
            dismissButton = {
                GlassTextButton(stringResource(R.string.common_cancel), onClick = { pendingDelete = null })
            },
            confirmButton = {
                GlassPillButton(
                    text = stringResource(R.string.common_delete),
                    onClick = {
                        viewModel.deleteCalendarEvent(delete) { deleted ->
                            if (deleted || viewModel.noticeCode.value == "CALENDAR_CONFLICT") {
                                pendingDelete = null
                            }
                        }
                    },
                    enabled = !state.busy,
                    destructive = true,
                )
            },
        )
    }
}

private data class CalendarEditorTarget(
    val event: AccountCalendarEvent?,
    val date: String,
)

@Composable
private fun CalendarEventCard(
    event: AccountCalendarEvent,
    busy: Boolean,
    onEdit: () -> Unit,
    onToggleDone: () -> Unit,
    onDelete: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(HertzDimensions.CardPadding)) {
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (event.done) MaterialTheme.colorScheme.onSurfaceVariant else HertzGlass.contentOnGlass(),
            )
            Text(
                text = buildString {
                    append(event.date)
                    if (event.endDate != null && event.endDate != event.date) append(" – ${event.endDate}")
                    if (event.time != null) {
                        append(" · ${event.time}")
                        if (event.endTime != null) append("–${event.endTime}")
                    } else {
                        append(" · ").append(stringResource(R.string.gerin_calendar_all_day))
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = HertzGlass.accentText(),
                modifier = Modifier.padding(top = HertzDimensions.Grid),
            )
            val notes = event.notes ?: event.description
            if (!notes.isNullOrBlank()) {
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = HertzDimensions.Grid),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassTextButton(
                    text = stringResource(R.string.gerin_feature_edit),
                    onClick = onEdit,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
                GlassTextButton(
                    text = stringResource(
                        if (event.done) R.string.gerin_calendar_reopen else R.string.gerin_calendar_mark_done,
                    ),
                    onClick = onToggleDone,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                )
                GlassTextButton(
                    text = stringResource(R.string.common_delete),
                    onClick = onDelete,
                    enabled = !busy,
                    destructive = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CalendarEventEditorDialog(
    target: CalendarEditorTarget,
    busy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (AccountCalendarEventInput) -> Unit,
    onUpdate: (AccountCalendarEvent, AccountCalendarEventInput) -> Unit,
) {
    val event = target.event
    var title by remember(target) { mutableStateOf(event?.title.orEmpty()) }
    var date by remember(target) { mutableStateOf(event?.date ?: target.date) }
    var endDate by remember(target) { mutableStateOf(event?.endDate?.takeIf { it != event.date }.orEmpty()) }
    var time by remember(target) { mutableStateOf(event?.time.orEmpty()) }
    var endTime by remember(target) { mutableStateOf(event?.endTime.orEmpty()) }
    var notes by remember(target) { mutableStateOf((event?.notes ?: event?.description).orEmpty()) }
    var done by remember(target) { mutableStateOf(event?.done == true) }
    val timeZone = remember(target) { event?.timeZone ?: ZoneId.systemDefault().id }
    val input = AccountCalendarEventInput(
        title = title.trim(),
        date = date.trim(),
        endDate = endDate.trim().ifBlank { null },
        time = time.trim().ifBlank { null },
        endTime = endTime.trim().ifBlank { null },
        timeZone = timeZone,
        notes = notes.trim().ifBlank { null },
        done = done,
    )
    val valid = isValidCalendarEventInput(input)

    HertzAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (event == null) R.string.gerin_calendar_add_event else R.string.gerin_calendar_edit_event,
                ),
            )
        },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
            ) {
                HertzTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.gerin_calendar_event_title)) },
                    singleLine = true,
                    enabled = !busy,
                )
                HertzTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text(stringResource(R.string.gerin_calendar_event_date)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = endDate,
                    onValueChange = { endDate = it },
                    label = { Text(stringResource(R.string.gerin_calendar_event_end_date)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = time,
                    onValueChange = { time = it },
                    label = { Text(stringResource(R.string.gerin_calendar_event_time)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = endTime,
                    onValueChange = { endTime = it },
                    label = { Text(stringResource(R.string.gerin_calendar_event_end_time)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                HertzTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.gerin_calendar_event_notes)) },
                    singleLine = false,
                    minLines = 2,
                    maxLines = 5,
                    enabled = !busy,
                    modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.GridMedium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.gerin_calendar_event_done),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    GlassSwitch(
                        checked = done,
                        onCheckedChange = { done = it },
                        enabled = !busy,
                        contentDescription = stringResource(R.string.gerin_calendar_event_done),
                    )
                }
                if (!valid && title.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.gerin_calendar_invalid),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
            }
        },
        dismissButton = {
            GlassTextButton(stringResource(R.string.common_cancel), onClick = onDismiss, enabled = !busy)
        },
        confirmButton = {
            GlassPillButton(
                text = stringResource(R.string.common_save),
                onClick = {
                    if (event == null) onCreate(input) else onUpdate(event, input)
                },
                enabled = !busy && valid,
            )
        },
    )
}

private fun AccountCalendarEvent.toInput(done: Boolean = this.done): AccountCalendarEventInput =
    AccountCalendarEventInput(
        title = title,
        date = date,
        endDate = endDate,
        time = time,
        endTime = endTime,
        timeZone = timeZone,
        notes = notes ?: description,
        done = done,
    )
