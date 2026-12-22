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
        assertEquals(listOf(FileSource.FILES, FileSource.PHOTO, FileSource.VIDEO), fileSources(AcceptedFiles(), capture = false))
        assertEquals(listOf(FileSource.FILES, FileSource.PHOTO), fileSources(AcceptedFiles(listOf("image/*")), capture = false))
        assertEquals(listOf(FileSource.FILES, FileSource.VIDEO), fileSources(AcceptedFiles(listOf("video/mp4")), capture = false))
        assertEquals(listOf(FileSource.FILES), fileSources(AcceptedFiles(listOf("application/pdf")), capture = false))
        assertEquals(listOf(FileSource.FILES, FileSource.PHOTO, FileSource.VIDEO), fileSources(AcceptedFiles(listOf("*/*")), capture = false))
    }

    // capture="user" asks for the camera straight away.
    @Test fun aFieldThatCapturesGoesStraightToTheCamera() {
        assertEquals(listOf(FileSource.PHOTO), fileSources(AcceptedFiles(listOf("image/*")), capture = true))
        assertEquals(listOf(FileSource.PHOTO, FileSource.VIDEO), fileSources(AcceptedFiles(), capture = true))
        assertEquals(listOf(FileSource.FILES), fileSources(AcceptedFiles(listOf("application/pdf")), capture = true))
    }

    @Test fun extensionsAreTurnedIntoTypesForThePicker() {
        val lookup = mapOf("jpg" to "image/jpeg", "pdf" to "application/pdf")::get
        assertEquals(AcceptedFiles(listOf("image/jpeg", "application/pdf", "text/plain")), acceptedTypes(listOf(".JPG", ".pdf", "Text/Plain"), lookup))
        assertArrayEquals(arrayOf("*/*"), pickerTypes(AcceptedFiles()))
        assertArrayEquals(arrayOf("image/jpeg"), pickerTypes(AcceptedFiles(listOf("image/jpeg"))))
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

    // A phone may not know .hwpx. Showing only the types it does know would leave the user unable to pick a file
    // the page takes, so then every file can be picked; the camera is still not offered for documents.
    @Test fun anExtensionThePhoneDoesNotKnowOpensThePickerToEveryFile() {
        val accepted = acceptedTypes(listOf(".pdf", ".hwpx")) { mapOf("pdf" to "application/pdf")[it] }
        assertArrayEquals(arrayOf("*/*"), pickerTypes(accepted))
        assertEquals(listOf(FileSource.FILES), fileSources(accepted, capture = false))
        val only = acceptedTypes(listOf(".hwpx")) { null }
        assertArrayEquals(arrayOf("*/*"), pickerTypes(only))
        assertEquals(listOf(FileSource.FILES), fileSources(only, capture = false))
    }

    @Test fun everyDayOfTheLastMonthOrWeekCanBePicked() {
        val dec = parseDay(DateKind.MONTH, "2026-12")
        assertEquals(true, inRange(DateKind.MONTH, LocalDate.of(2026, 12, 31), min = null, max = dec))
        assertEquals(false, inRange(DateKind.MONTH, LocalDate.of(2027, 1, 1), min = null, max = dec))
        assertEquals(true, inRange(DateKind.MONTH, LocalDate.of(2026, 12, 1), min = dec, max = dec))
        assertEquals(false, inRange(DateKind.MONTH, LocalDate.of(2026, 11, 30), min = dec, max = null))
        val week = parseDay(DateKind.WEEK, "2026-W51")
        assertEquals("Sunday", true, inRange(DateKind.WEEK, LocalDate.of(2026, 12, 20), min = week, max = week))
        assertEquals("the Monday after", false, inRange(DateKind.WEEK, LocalDate.of(2026, 12, 21), min = null, max = week))
        val day = LocalDate.of(2026, 12, 19)
        assertEquals(true, inRange(DateKind.DATE, day, min = day, max = day))
        assertEquals(false, inRange(DateKind.DATE, day.plusDays(1), min = null, max = day))
    }

    // An advert inside a page can call alert(); the user has to see it is not the page speaking.
    @Test fun aDialogIsSaidToComeFromWhereItComesFrom() {
        val page = "https://www.naver.com/news?x=1"
        assertEquals(DialogSource("www.naver.com"), dialogSource("The page at https://www.naver.com says:", page))
        assertEquals(DialogSource("ads.example", inside = "www.naver.com"), dialogSource("The page at https://ads.example says:", page))
        assertEquals(DialogSource("ads.example", inside = "www.naver.com"), dialogSource("https://ads.example:8443 페이지 메시지:", page))
        assertEquals(DialogSource("localhost"), dialogSource("Message from http://localhost:8765:", "http://localhost:8765/a"))
        assertEquals("a part with no address of its own is not passed off as the page", DialogSource(""), dialogSource("이 페이지 메시지:", page))
        assertEquals(DialogSource(""), dialogSource(null, page))
    }

    // Another app's file picker could answer with the address of one of this app's own files.
    @Test fun onlyFilesFromOutsideTheAppAreTakenFromAPicker() {
        val app = "dev.agentbrowser"
        assertEquals(true, isOutsideFile("content", "media", app))
        assertEquals(true, isOutsideFile("content", "com.android.providers.downloads.documents", app))
        assertEquals(false, isOutsideFile("file", "", app))
        assertEquals(false, isOutsideFile("content", "dev.agentbrowser.files", app))
        assertEquals(false, isOutsideFile("content", "0@dev.agentbrowser.files", app))
        assertEquals(false, isOutsideFile("content", null, app))
        assertEquals(false, isOutsideFile(null, null, app))
    }
}
