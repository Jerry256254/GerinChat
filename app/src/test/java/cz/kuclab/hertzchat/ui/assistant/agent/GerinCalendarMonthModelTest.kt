package cz.kuclab.hertzchat.ui.assistant.agent

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GerinCalendarMonthModelTest {
    private val december2026 = YearMonth.of(2026, 12)

    @Test
    fun `December 2026 Monday-first grid has 42 cells and dimmed adjacent days`() {
        val model = buildCalendarMonth(
            month = december2026,
            locale = Locale.GERMANY,
            today = LocalDate.of(2026, 12, 15),
        )

        assertEquals(DayOfWeek.MONDAY, model.firstDayOfWeek)
        assertEquals(
            listOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
                DayOfWeek.SATURDAY,
                DayOfWeek.SUNDAY,
            ),
            model.weekdays,
        )
        assertEquals(CALENDAR_MONTH_CELL_COUNT, model.cells.size)
        assertEquals(LocalDate.of(2026, 11, 30), model.cells.first().date)
        assertEquals(LocalDate.of(2026, 12, 1), model.cells[1].date)
        assertEquals(LocalDate.of(2026, 12, 31), model.cells[31].date)
        assertEquals(LocalDate.of(2027, 1, 10), model.cells.last().date)
        assertEquals(31, model.cells.count { cell -> cell.isCurrentMonth })
        assertFalse(model.cells.first().isCurrentMonth)
        assertTrue(model.cells[1].isCurrentMonth)
        assertFalse(model.cells.last().isCurrentMonth)
    }

    @Test
    fun `Sunday-first locale moves both weekday order and grid boundaries`() {
        val model = buildCalendarMonth(
            month = december2026,
            locale = Locale.US,
            today = LocalDate.of(2026, 12, 15),
        )

        assertEquals(DayOfWeek.SUNDAY, model.firstDayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, model.weekdays.first())
        assertEquals(DayOfWeek.SATURDAY, model.weekdays.last())
        assertEquals(LocalDate.of(2026, 11, 29), model.cells.first().date)
        assertEquals(LocalDate.of(2026, 12, 1), model.cells[2].date)
        assertEquals(LocalDate.of(2027, 1, 9), model.cells.last().date)
        assertEquals(CALENDAR_MONTH_CELL_COUNT, model.cells.size)
    }

    @Test
    fun `event markers cover every day in a span and count overlapping events`() {
        val multiDay = parseCalendarEventSpan("2026-12-24", "2026-12-26")
        val sameDay = parseCalendarEventSpan("2026-12-24")
        checkNotNull(multiDay)
        checkNotNull(sameDay)
        val model = buildCalendarMonth(
            month = december2026,
            locale = Locale.GERMANY,
            today = LocalDate.of(2026, 12, 15),
            eventSpans = listOf(multiDay, sameDay),
        )

        assertEquals(2, model.cellOn("2026-12-24").eventCount)
        assertEquals(1, model.cellOn("2026-12-25").eventCount)
        assertEquals(1, model.cellOn("2026-12-26").eventCount)
        assertEquals(0, model.cellOn("2026-12-27").eventCount)
        assertTrue(model.cellOn("2026-12-24").hasEvents)
        assertFalse(model.cellOn("2026-12-27").hasEvents)
    }

    @Test
    fun `selected and today flags are independent including adjacent cells`() {
        val model = buildCalendarMonth(
            month = december2026,
            locale = Locale.GERMANY,
            today = LocalDate.of(2026, 11, 30),
            selectedDate = LocalDate.of(2027, 1, 1),
        )

        assertTrue(model.cells.first().isToday)
        assertFalse(model.cells.first().isSelected)
        assertTrue(model.cellOn("2027-01-01").isSelected)
        assertFalse(model.cellOn("2027-01-01").isToday)
        assertEquals(1, model.cells.count { cell -> cell.isToday })
        assertEquals(1, model.cells.count { cell -> cell.isSelected })
    }

    @Test
    fun `invalid and reversed event spans cannot create markers`() {
        assertNull(parseCalendarEventSpan("2026-02-30"))
        assertNull(parseCalendarEventSpan("2026-12-24", "2026-12-23"))
        assertNull(parseCalendarEventSpan("not-a-date"))
        assertEquals(
            LocalDate.of(2026, 12, 24),
            parseCalendarEventSpan("2026-12-24", "")?.start,
        )
    }

    @Test
    fun `default selection uses today only in the displayed month`() {
        val today = LocalDate.of(2026, 12, 15)
        assertEquals(today, defaultCalendarSelectedDate(december2026, today))
        assertEquals(
            LocalDate.of(2027, 1, 1),
            defaultCalendarSelectedDate(YearMonth.of(2027, 1), today),
        )
    }

    private fun CalendarMonthModel.cellOn(date: String): CalendarDayCell =
        cells.single { cell -> cell.date == LocalDate.parse(date) }
}
