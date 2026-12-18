package dev.agentbrowser.prompt

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PromptModelsTest {
    // <select>: options, an <optgroup> with its own, a separator.
    @Test fun aListIsShownAsRowsWithGroupsAsHeadings() {
        val rows = optionRows(
            listOf(
                ChoiceNode("a", "Apple"),
                ChoiceNode("g", "Group", children = listOf(ChoiceNode("b", "Banana", disabled = true), ChoiceNode("c", "Cherry", selected = true))),
                ChoiceNode("s", "", separator = true),
                ChoiceNode("d", "Date"),
            ),
        )
        assertEquals(
            listOf(
                OptionRow.Option("a", "Apple", indent = 0, enabled = true, selected = false),
                OptionRow.Heading("Group"),
                OptionRow.Option("b", "Banana", indent = 1, enabled = false, selected = false),
                OptionRow.Option("c", "Cherry", indent = 1, enabled = true, selected = true),
                OptionRow.Divider,
                OptionRow.Option("d", "Date", indent = 0, enabled = true, selected = false),
            ),
            rows,
        )
    }

    @Test fun aDisabledGroupDisablesItsOptions() {
        val rows = optionRows(listOf(ChoiceNode("g", "Off", disabled = true, children = listOf(ChoiceNode("x", "X")))))
        assertEquals(OptionRow.Option("x", "X", indent = 1, enabled = false, selected = false), rows[1])
    }

    @Test fun datesAreReadAndWrittenInTheFormsPagesUse() {
        assertEquals(LocalDate.of(2026, 12, 19), parseDay(DateKind.DATE, "2026-12-19"))
        assertEquals("2026-12-19", formatValue(DateKind.DATE, LocalDate.of(2026, 12, 19), null))
        assertEquals(LocalDate.of(2026, 12, 1), parseDay(DateKind.MONTH, "2026-12"))
        assertEquals("2026-12", formatValue(DateKind.MONTH, LocalDate.of(2026, 12, 19), null))
        assertEquals(LocalDate.of(2026, 12, 19), parseDay(DateKind.DATE_TIME, "2026-12-19T09:05"))
        assertEquals(LocalTime.of(9, 5), parseClock(DateKind.DATE_TIME, "2026-12-19T09:05"))
        assertEquals("2026-12-19T09:05", formatValue(DateKind.DATE_TIME, LocalDate.of(2026, 12, 19), LocalTime.of(9, 5)))
        assertEquals(LocalTime.of(9, 5, 30), parseClock(DateKind.TIME, "09:05:30"))
        assertEquals("21:40", formatValue(DateKind.TIME, null, LocalTime.of(21, 40)))
        assertNull(parseDay(DateKind.DATE, ""))
        assertNull(parseDay(DateKind.DATE, "not a date"))
        assertNull(parseClock(DateKind.TIME, null))
    }

    // ISO weeks: 2026 has 53 of them, and 1 January 2027 still belongs to its last.
    @Test fun weeksFollowTheIsoCalendar() {
        assertEquals("2026-W51", formatValue(DateKind.WEEK, LocalDate.of(2026, 12, 19), null))
        assertEquals("2026-W53", formatValue(DateKind.WEEK, LocalDate.of(2027, 1, 1), null))
        assertEquals(LocalDate.of(2026, 12, 14), parseDay(DateKind.WEEK, "2026-W51"))
        assertEquals(LocalDate.of(2025, 12, 29), parseDay(DateKind.WEEK, "2026-W01"))
    }

    @Test fun theCalendarCountsDaysInUtcMillis() {
        val day = LocalDate.of(2026, 12, 19)
        assertEquals(day, dayOfUtcMillis(utcMillis(day)))
        assertEquals(day, dayOfUtcMillis(utcMillis(day) + 23 * 3_600_000L))
    }

    @Test fun filesCanComeFromTheCameraWhenThePageTakesPicturesOrVideos() {
        assertEquals(listOf(FileSource.FILES, FileSource.PHOTO, FileSource.VIDEO), fileSources(emptyList(), capture = false))
        assertEquals(listOf(FileSource.FILES, FileSource.PHOTO), fileSources(listOf("image/*"), capture = false))
        assertEquals(listOf(FileSource.FILES, FileSource.VIDEO), fileSources(listOf("video/mp4"), capture = false))
        assertEquals(listOf(FileSource.FILES), fileSources(listOf("application/pdf"), capture = false))
        assertEquals(listOf(FileSource.FILES, FileSource.PHOTO, FileSource.VIDEO), fileSources(listOf("*/*"), capture = false))
    }

    // capture="user" asks for the camera straight away.
    @Test fun aFieldThatCapturesGoesStraightToTheCamera() {
        assertEquals(listOf(FileSource.PHOTO), fileSources(listOf("image/*"), capture = true))
        assertEquals(listOf(FileSource.PHOTO, FileSource.VIDEO), fileSources(emptyList(), capture = true))
        assertEquals(listOf(FileSource.FILES), fileSources(listOf("application/pdf"), capture = true))
    }

    @Test fun extensionsAreTurnedIntoTypesForThePicker() {
        val lookup = mapOf("jpg" to "image/jpeg", "pdf" to "application/pdf")::get
        assertEquals(listOf("image/jpeg", "application/pdf", "text/plain"), acceptedTypes(listOf(".JPG", ".pdf", ".weird", "Text/Plain"), lookup))
        assertArrayEquals(arrayOf("*/*"), pickerTypes(emptyList()))
        assertArrayEquals(arrayOf("image/jpeg"), pickerTypes(listOf("image/jpeg")))
    }

    @Test fun coloursAreWrittenAsSixDigitHex() {
        assertEquals("#aabbcc", normalizeColor("#ABC"))
        assertEquals("#12a4ff", normalizeColor("12A4FF"))
        assertEquals("#12a4ff", normalizeColor(" #12a4ff "))
        assertNull(normalizeColor("#12345"))
        assertNull(normalizeColor("blue"))
    }

    // A page showing dialog after dialog, each straight after the last was answered, builds a streak; a pause ends it.
    @Test fun dialogsInQuickSuccessionMakeAStreak() {
        assertEquals(1, nextStreak(previous = 0, lastAnsweredAt = null, now = 10_000))
        assertEquals(2, nextStreak(previous = 1, lastAnsweredAt = 9_500, now = 10_000))
        assertEquals(3, nextStreak(previous = 2, lastAnsweredAt = 9_000, now = 10_000))
        assertEquals(1, nextStreak(previous = 5, lastAnsweredAt = 5_000, now = 10_000))
        assertEquals(false, offersToStop(2))
        assertEquals(true, offersToStop(3))
    }
}
