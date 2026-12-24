package cz.kuclab.hertzchat.ui.assistant.agent

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale

/** Fixed six-week geometry keeps the floating month window from changing height. */
internal const val CALENDAR_DAYS_PER_WEEK = 7
internal const val CALENDAR_MONTH_CELL_COUNT = 42

/** A bounded way to test event occupancy without iterating a potentially long range. */
internal data class CalendarEventSpan(
    val start: LocalDate,
    val end: LocalDate,
) {
    init {
        require(!end.isBefore(start)) { "Calendar event end must not precede its start" }
    }

    fun includes(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

internal data class CalendarDayCell(
    val date: LocalDate,
    val isCurrentMonth: Boolean,
    val isSelected: Boolean,
    val isToday: Boolean,
    val eventCount: Int,
) {
    val hasEvents: Boolean
        get() = eventCount > 0
}

internal data class CalendarMonthModel(
    val month: YearMonth,
    val locale: Locale,
    val firstDayOfWeek: DayOfWeek,
    val weekdays: List<DayOfWeek>,
    val cells: List<CalendarDayCell>,
)

/**
 * Parses the API's ISO dates into a span. Invalid and reversed ranges are ignored
 * by the grid rather than crashing composition or producing misleading markers.
 */
internal fun parseCalendarEventSpan(date: String, endDate: String? = null): CalendarEventSpan? {
    val start = parseIsoCalendarDate(date) ?: return null
    val end = if (endDate.isNullOrBlank()) {
        start
    } else {
        parseIsoCalendarDate(endDate) ?: return null
    }
    if (end.isBefore(start)) return null
    return CalendarEventSpan(start = start, end = end)
}

/**
 * Builds exactly 42 cells in the locale's first-day-of-week order. Event spans
 * are tested against each cell, so a multi-year event cannot allocate a huge list.
 */
internal fun buildCalendarMonth(
    month: YearMonth,
    locale: Locale,
    today: LocalDate,
    selectedDate: LocalDate? = null,
    eventSpans: List<CalendarEventSpan> = emptyList(),
): CalendarMonthModel {
    val firstDayOfWeek = WeekFields.of(locale).firstDayOfWeek
    val weekdays = List(CALENDAR_DAYS_PER_WEEK) { index ->
        firstDayOfWeek.plus(index.toLong())
    }
    val firstOfMonth = month.atDay(1)
    val leadingCells = (firstOfMonth.dayOfWeek.value - firstDayOfWeek.value + CALENDAR_DAYS_PER_WEEK) %
        CALENDAR_DAYS_PER_WEEK
    val gridStart = firstOfMonth.minusDays(leadingCells.toLong())
    val cells = List(CALENDAR_MONTH_CELL_COUNT) { index ->
        val date = gridStart.plusDays(index.toLong())
        CalendarDayCell(
            date = date,
            isCurrentMonth = YearMonth.from(date) == month,
            isSelected = date == selectedDate,
            isToday = date == today,
            eventCount = eventSpans.count { span -> span.includes(date) },
        )
    }
    return CalendarMonthModel(
        month = month,
        locale = locale,
        firstDayOfWeek = firstDayOfWeek,
        weekdays = weekdays,
        cells = cells,
    )
}

/** Today is the useful initial selection only when its month is visible. */
internal fun defaultCalendarSelectedDate(month: YearMonth, today: LocalDate): LocalDate =
    if (YearMonth.from(today) == month) today else month.atDay(1)

private fun parseIsoCalendarDate(value: String): LocalDate? {
    if (value.length != 10) return null
    return runCatching { LocalDate.parse(value) }
        .getOrNull()
        ?.takeIf { parsed -> parsed.toString() == value }
}
