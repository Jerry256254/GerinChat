package cz.kuclab.hertzchat.ui.assistant.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cz.kuclab.hertzchat.R
import cz.kuclab.hertzchat.network.agent.account.AccountCalendarEvent
import cz.kuclab.hertzchat.network.agent.account.AccountCalendarEventInput
import cz.kuclab.hertzchat.network.agent.account.isValidCalendarEventInput
import cz.kuclab.hertzchat.ui.common.GlassCircleButton
import cz.kuclab.hertzchat.ui.common.GlassDivider
import cz.kuclab.hertzchat.ui.common.GlassPillButton
import cz.kuclab.hertzchat.ui.common.GlassSurface
import cz.kuclab.hertzchat.ui.common.GlassSwitch
import cz.kuclab.hertzchat.ui.common.GlassTextButton
import cz.kuclab.hertzchat.ui.common.HertzAlertDialog
import cz.kuclab.hertzchat.ui.common.HertzGlass
import cz.kuclab.hertzchat.ui.common.HertzTextField
import cz.kuclab.hertzchat.ui.theme.HertzDimensions
import cz.kuclab.hertzchat.ui.theme.HertzIcons
import cz.kuclab.hertzchat.ui.theme.HertzShapes
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun CalendarAgendaFeature(
    viewModel: GerinFeaturesViewModel,
    onBack: () -> Unit,
) {
    val noticeCode by viewModel.noticeCode.collectAsState()
    CalendarAgendaFeature(
        viewModel = viewModel,
        noticeCode = noticeCode,
        onBack = onBack,
    )
}

@Composable
internal fun CalendarAgendaFeature(
    viewModel: GerinFeaturesViewModel,
    noticeCode: String?,
    onBack: () -> Unit,
) {
    val state by viewModel.accountCalendarEvents.collectAsState()
    val month by viewModel.agendaMonth.collectAsState()
    val locale = Locale.getDefault()
    val today = LocalDate.now()
    var selectedDateState by remember { mutableStateOf<LocalDate?>(null) }
    var editorTarget by remember { mutableStateOf<CalendarEditorTarget?>(null) }
    var pendingDelete by remember { mutableStateOf<AccountCalendarEvent?>(null) }
    val events = state.data?.events.orEmpty()
    val selectedDate = selectedDateState?.takeIf { date -> YearMonth.from(date) == month }
        ?: defaultCalendarSelectedDate(month, today)
    val eventsWithSpans = remember(events) {
        events.map { event -> event to parseCalendarEventSpan(event.date, event.endDate) }
    }
    val eventSpans = remember(eventsWithSpans) { eventsWithSpans.mapNotNull { it.second } }
    val monthModel = remember(month, locale, today, selectedDate, eventSpans) {
        buildCalendarMonth(
            month = month,
            locale = locale,
            today = today,
            selectedDate = selectedDate,
            eventSpans = eventSpans,
        )
    }
    val selectedEvents = remember(eventsWithSpans, selectedDate) {
        eventsWithSpans
            .filter { (_, span) -> span?.includes(selectedDate) == true }
            .map { it.first }
    }
    val errorCode = state.errorCode
    val domainConflictHandled = errorCode == "E_VERSION_CONFLICT" && noticeCode == "CALENDAR_CONFLICT"
    val configuration = LocalConfiguration.current
    val contentMaxHeight = minOf(
        HertzDimensions.CalendarDialogContentMaxHeight,
        (configuration.screenHeightDp * HertzDimensions.CalendarDialogMaxScreenFraction).dp,
    )

    HertzAlertDialog(
        onDismissRequest = onBack,
        modifier = Modifier.widthIn(max = HertzDimensions.DialogMaxWidth),
        title = { Text(stringResource(R.string.gerin_profile_open_calendar)) },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = contentMaxHeight),
            ) {
                item(key = "subtitle") {
                    Text(
                        text = stringResource(R.string.gerin_calendar_agenda_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.busy) {
                    item(key = "loading") {
                        CalendarStatusMessage(
                            text = stringResource(R.string.gerin_feature_loading),
                            color = HertzGlass.accentText(),
                        )
                    }
                }
                if (noticeCode != null) {
                    item(key = "notice") {
                        CalendarStatusMessage(
                            text = featureNoticeText(noticeCode),
                            color = HertzGlass.contentOnGlass(),
                        )
                    }
                }
                if (errorCode != null && !domainConflictHandled) {
                    item(key = "error") {
                        CalendarStatusMessage(
                            text = featureErrorText(errorCode),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                item(key = "month_controls") {
                    CalendarMonthControls(
                        month = month,
                        locale = locale,
                        busy = state.busy,
                        onPrevious = {
                            val target = month.minusMonths(1)
                            selectedDateState = defaultCalendarSelectedDate(target, today)
                            viewModel.changeAgendaMonth(target)
                        },
                        onNext = {
                            val target = month.plusMonths(1)
                            selectedDateState = defaultCalendarSelectedDate(target, today)
                            viewModel.changeAgendaMonth(target)
                        },
                        onToday = {
                            selectedDateState = today
                            viewModel.changeAgendaMonth(YearMonth.from(today))
                        },
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
                item(key = "month_grid") {
                    CalendarMonthGrid(
                        model = monthModel,
                        locale = locale,
                        busy = state.busy,
                        onDateClick = { date ->
                            selectedDateState = date
                            val target = YearMonth.from(date)
                            if (target != month) viewModel.changeAgendaMonth(target)
                        },
                        modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                    )
                }
                item(key = "selected_date") {
                    Text(
                        text = selectedDate.format(
                            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HertzGlass.contentOnGlass(),
                        modifier = Modifier.padding(top = HertzDimensions.GridLarge),
                    )
                }
                if (selectedEvents.isEmpty() && !state.busy) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.gerin_feature_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = HertzDimensions.GridMedium),
                        )
                    }
                } else {
                    itemsIndexed(
                        items = selectedEvents,
                        key = { _, event -> event.id },
                    ) { index, event ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (index > 0) {
                                GlassDivider(
                                    modifier = Modifier.padding(vertical = HertzDimensions.GridMedium),
                                )
                            }
                            CalendarEventRow(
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
                }
                item(key = "bottom_spacer") {
                    Box(modifier = Modifier.height(HertzDimensions.GridLarge))
                }
            }
        },
        dismissButton = {
            GlassTextButton(text = stringResource(R.string.common_close), onClick = onBack)
        },
        confirmButton = {
            GlassPillButton(
                text = stringResource(R.string.gerin_calendar_add_event),
                icon = HertzIcons.Plus,
                onClick = {
                    editorTarget = CalendarEditorTarget(event = null, date = selectedDate.toString())
                },
                enabled = !state.busy,
            )
        },
    )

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

@Composable
private fun CalendarMonthControls(
    month: YearMonth,
    locale: Locale,
    busy: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
        ) {
            GlassCircleButton(
                icon = HertzIcons.ChevronLeft,
                contentDescription = stringResource(R.string.gerin_calendar_previous_month),
                onClick = onPrevious,
                enabled = !busy,
                visualSize = HertzDimensions.ControlVisualSize,
            )
            Text(
                text = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = HertzGlass.contentOnGlass(),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            GlassCircleButton(
                icon = HertzIcons.ChevronRight,
                contentDescription = stringResource(R.string.gerin_calendar_next_month),
                onClick = onNext,
                enabled = !busy,
                visualSize = HertzDimensions.ControlVisualSize,
            )
        }
        GlassTextButton(
            text = stringResource(R.string.gerin_calendar_today),
            onClick = onToday,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().padding(top = HertzDimensions.Grid),
        )
    }
}

@Composable
private fun CalendarMonthGrid(
    model: CalendarMonthModel,
    locale: Locale,
    busy: Boolean,
    onDateClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = HertzShapes.Control,
        fill = HertzGlass.fill(),
        shadowElevation = HertzDimensions.NoElevation,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HertzDimensions.GridMedium),
            verticalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HertzDimensions.CalendarWeekdayMinHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                model.weekdays.forEach { day ->
                    Text(
                        text = day.getDisplayName(TextStyle.SHORT, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            model.cells.chunked(CALENDAR_DAYS_PER_WEEK).forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HertzDimensions.Grid),
                ) {
                    week.forEach { cell ->
                        CalendarDayCell(
                            cell = cell,
                            locale = locale,
                            busy = busy,
                            onClick = { onDateClick(cell.date) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    cell: CalendarDayCell,
    locale: Locale,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = cell.isSelected
    val contentColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        cell.isToday -> HertzGlass.accentText()
        !cell.isCurrentMonth -> MaterialTheme.colorScheme.outline
        else -> HertzGlass.contentOnGlass()
    }
    val dotColor = when {
        selected -> MaterialTheme.colorScheme.onPrimary
        !cell.isCurrentMonth -> contentColor
        else -> HertzGlass.accentText()
    }
    val dateDescription = remember(cell.date, locale) {
        cell.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
    }
    GlassSurface(
        modifier = modifier
            .heightIn(min = HertzDimensions.CalendarDayCellMinHeight)
            .semantics { contentDescription = dateDescription },
        shape = HertzShapes.Control,
        fill = when {
            selected -> MaterialTheme.colorScheme.primary
            cell.isToday -> HertzGlass.fillRaised()
            else -> Color.Transparent
        },
        showEdge = selected || cell.isToday,
        shadowElevation = HertzDimensions.NoElevation,
        onClick = onClick,
        enabled = !busy,
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(vertical = HertzDimensions.Grid),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = cell.date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected || cell.isToday) FontWeight.Bold else FontWeight.Normal,
                color = contentColor,
                maxLines = 1,
            )
            Row(
                modifier = Modifier
                    .padding(top = HertzDimensions.Grid)
                    .height(HertzDimensions.CalendarEventDotAreaHeight),
                horizontalArrangement = Arrangement.spacedBy(HertzDimensions.CalendarEventDotGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(minOf(cell.eventCount, HertzDimensions.CalendarMaxEventDots)) {
                    Box(
                        Modifier
                            .size(HertzDimensions.CalendarEventDotSize)
                            .clip(HertzShapes.Pill)
                            .background(dotColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarStatusMessage(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = HertzDimensions.GridMedium),
    )
}

private data class CalendarEditorTarget(
    val event: AccountCalendarEvent?,
    val date: String,
)

@Composable
private fun CalendarEventRow(
    event: AccountCalendarEvent,
    busy: Boolean,
    onEdit: () -> Unit,
    onToggleDone: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = HertzDimensions.GridMedium)) {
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
                modifier = Modifier
                    .heightIn(max = HertzDimensions.CalendarEditorMaxHeight)
                    .verticalScroll(rememberScrollState()),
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
