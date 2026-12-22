package dev.agentbrowser.prompt

import dev.agentbrowser.site.siteOf
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.IsoFields

/** One entry of a page's list (a `<select>`), apart from the engine's own type so it can be tested. */
data class ChoiceNode(
    val id: String,
    val label: String,
    val disabled: Boolean = false,
    val selected: Boolean = false,
    val separator: Boolean = false,
    /** The options of an `<optgroup>`; null for an option. */
    val children: List<ChoiceNode>? = null,
)

/** A line of the list as shown: an option, a group's name, or a line between options. */
sealed interface OptionRow {
    data class Option(val id: String, val label: String, val indent: Int, val enabled: Boolean, val selected: Boolean) : OptionRow
    data class Heading(val label: String) : OptionRow
    data object Divider : OptionRow
}

/** The list a page offers, flattened for showing: a group's options follow its name, indented. */
fun optionRows(nodes: List<ChoiceNode>, indent: Int = 0, groupDisabled: Boolean = false): List<OptionRow> =
    nodes.flatMap { node ->
        when {
            node.separator -> listOf(OptionRow.Divider)
            node.children != null ->
                listOf(OptionRow.Heading(node.label)) + optionRows(node.children, indent + 1, groupDisabled || node.disabled)
            else -> listOf(OptionRow.Option(node.id, node.label, indent, !(groupDisabled || node.disabled), node.selected))
        }
    }

/** The kinds of date and time field a page can have. */
enum class DateKind { DATE, MONTH, WEEK, TIME, DATE_TIME }

private val WEEK = Regex("""(\d{4,})-W(\d{2})""")

/** The day a field's value stands for: the first of a month, the Monday of a week; null when there is none. */
fun parseDay(kind: DateKind, value: String?): LocalDate? {
    if (value.isNullOrBlank()) return null
    return runCatching {
        when (kind) {
            DateKind.DATE -> LocalDate.parse(value)
            DateKind.MONTH -> LocalDate.parse("$value-01")
            DateKind.WEEK -> {
                val (year, week) = WEEK.matchEntire(value)!!.destructured
                LocalDate.of(year.toInt(), 1, 4)
                    .with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, week.toLong())
                    .with(DayOfWeek.MONDAY)
            }
            DateKind.DATE_TIME -> LocalDate.parse(value.substringBefore('T'))
            DateKind.TIME -> null
        }
    }.getOrNull()
}

/** The time of day in a time field's value, or in a date-and-time field's; null when there is none. */
fun parseClock(kind: DateKind, value: String?): LocalTime? {
    if (value.isNullOrBlank()) return null
    return runCatching {
        when (kind) {
            DateKind.TIME -> LocalTime.parse(value)
            DateKind.DATE_TIME -> LocalTime.parse(value.substringAfter('T'))
            else -> null
        }
    }.getOrNull()
}

private fun clock(time: LocalTime): String =
    if (time.second == 0) "%02d:%02d".format(time.hour, time.minute) else "%02d:%02d:%02d".format(time.hour, time.minute, time.second)

/** The value a page expects for the day and time the user picked. */
fun formatValue(kind: DateKind, day: LocalDate?, time: LocalTime?): String = when (kind) {
    DateKind.DATE -> day?.toString().orEmpty()
    DateKind.MONTH -> day?.let { "%04d-%02d".format(it.year, it.monthValue) }.orEmpty()
    DateKind.WEEK -> day?.let { "%04d-W%02d".format(it.get(IsoFields.WEEK_BASED_YEAR), it.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)) }.orEmpty()
    DateKind.TIME -> time?.let(::clock).orEmpty()
    DateKind.DATE_TIME -> if (day == null) "" else "${day}T${clock(time ?: LocalTime.MIDNIGHT)}"
}

private const val DAY_MS = 86_400_000L

/**
 * Whether [day] may be picked for a field that takes [min] to [max]. A month or a week counts as a whole: any of
 * its days stands for it, though the field's own limits name only its first.
 */
fun inRange(kind: DateKind, day: LocalDate, min: LocalDate?, max: LocalDate?): Boolean {
    val picked = when (kind) {
        DateKind.MONTH -> day.withDayOfMonth(1)
        DateKind.WEEK -> day.with(DayOfWeek.MONDAY)
        else -> day
    }
    return (min == null || !picked.isBefore(min)) && (max == null || !picked.isAfter(max))
}

/** The calendar on screen counts days as midnight UTC, in milliseconds. */
fun utcMillis(day: LocalDate): Long = day.toEpochDay() * DAY_MS
fun dayOfUtcMillis(millis: Long): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(millis, DAY_MS))

/** Where a file for a page's file field can come from. */
enum class FileSource { FILES, PHOTO, VIDEO }

/**
 * The [types] a file field takes, none of them meaning any. [unknown] is set when it also takes files the phone
 * has no type for, such as an extension Android has not heard of.
 */
data class AcceptedFiles(val types: List<String> = emptyList(), val unknown: Boolean = false)

/**
 * What the user is offered for a file field that takes [accepted]: their files, and the camera when the field
 * takes pictures or videos. A field asking to capture goes to the camera alone, unless it takes neither.
 */
fun fileSources(accepted: AcceptedFiles, capture: Boolean): List<FileSource> {
    val types = accepted.types
    val any = (types.isEmpty() && !accepted.unknown) || types.any { it == "*/*" || it == "*" }
    val photos = any || types.any { it.startsWith("image/") }
    val videos = any || types.any { it.startsWith("video/") }
    val camera = listOfNotNull(FileSource.PHOTO.takeIf { photos }, FileSource.VIDEO.takeIf { videos })
    return when {
        capture && camera.isNotEmpty() -> camera
        else -> listOf(FileSource.FILES) + camera
    }
}

/** What a field takes, with extensions (".jpg") turned into types where [typeOf] knows them, lower-cased. */
fun acceptedTypes(raw: List<String>, typeOf: (String) -> String?): AcceptedFiles {
    val items = raw.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    val types = items.map { if (it.startsWith(".")) typeOf(it.drop(1)) else it }
    return AcceptedFiles(types.filterNotNull(), unknown = null in types)
}

/**
 * The types the system's file picker is told to show. It greys out everything else, so a field that also takes
 * files of an unknown type has it show all of them; the page checks what it is given anyway.
 */
fun pickerTypes(accepted: AcceptedFiles): Array<String> =
    if (accepted.types.isEmpty() || accepted.unknown) arrayOf("*/*") else accepted.types.toTypedArray()

private val HEX = Regex("""#?([0-9a-fA-F]{3}|[0-9a-fA-F]{6})""")

/** A colour as a page's colour field takes it, "#rrggbb"; null for anything else. */
fun normalizeColor(input: String): String? {
    val digits = HEX.matchEntire(input.trim())?.groupValues?.get(1)?.lowercase() ?: return null
    val six = if (digits.length == 3) digits.map { "$it$it" }.joinToString("") else digits
    return "#$six"
}

/** Who a dialog comes from: [site], shown [inside] another site's page when it is not the page itself. */
data class DialogSource(val site: String, val inside: String? = null)

private val WEB_ORIGIN = Regex("""https?://[\p{L}\p{N}._\-\[\]:]+""")

/**
 * Who an alert, a confirm or a prompt comes from. The engine's heading ("The page at https://a.example says:",
 * in whichever language) holds the address of the part of the page that called it, which can be an advert's; the
 * page's own address is not enough to go by. A heading without one comes from a part that has no address of its
 * own, and no site is named for it.
 */
fun dialogSource(heading: String?, pageAddress: String?): DialogSource {
    val site = heading?.let { WEB_ORIGIN.find(it) }?.value?.let(::siteOf) ?: return DialogSource("")
    return DialogSource(site, inside = pageAddress?.let(::siteOf)?.takeIf { it.isNotEmpty() && it != site })
}

/** How soon after one dialog is answered the next still counts as the same run of them. */
private const val STREAK_GAP_MS = 2_000L

/**
 * How many dialogs in a row a page has shown once it shows another at [now]: one more when the last was answered
 * moments ago, otherwise a new run. A page that keeps showing them would leave the user no way out.
 */
fun nextStreak(previous: Int, lastAnsweredAt: Long?, now: Long): Int =
    if (lastAnsweredAt != null && now - lastAnsweredAt < STREAK_GAP_MS) previous + 1 else 1

/** From the third dialog in a row, the user is offered to stop the page's dialogs. */
fun offersToStop(streak: Int): Boolean = streak >= 3
