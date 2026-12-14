package dev.sk2andy.materialbrowser.browser

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** HTML input types that engines delegate to a native date/time picker. */
enum class BrowserDateTimeInputType {
    Date,
    Month,
    Week,
    Time,
    DateTimeLocal,
}

data class BrowserTimeOfDay(val hour: Int, val minute: Int)

/**
 * Converts between HTML date/time input values and picker selections.
 *
 * Picker dates are UTC-midnight epoch milliseconds, matching Material 3 `DatePicker`. Values follow
 * the HTML "valid normalized" string formats; unparseable values are treated as absent.
 */
object BrowserDateTimePromptRules {
    fun hasDate(type: BrowserDateTimeInputType): Boolean = type != BrowserDateTimeInputType.Time

    fun hasTime(type: BrowserDateTimeInputType): Boolean =
        type == BrowserDateTimeInputType.Time || type == BrowserDateTimeInputType.DateTimeLocal

    /** Sanitized bound or default value, or null when it does not parse for [type]. */
    fun sanitizedValue(type: BrowserDateTimeInputType, value: String?): String? {
        val candidate = value?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_VALUE_LENGTH }
            ?: return null
        val valid = if (hasDate(type)) dateRange(type, candidate) != null else parseTime(candidate) != null
        return candidate.takeIf { valid }
    }

    /** Initial picker date: the current value, else today, clamped into the [min, max] range. */
    fun initialDateMillis(
        type: BrowserDateTimeInputType,
        value: String?,
        minValue: String?,
        maxValue: String?,
        todayMillis: Long,
    ): Long? {
        if (!hasDate(type)) return null
        val selected = value?.let { dateRange(type, it)?.start }
            ?: LocalDate.fromEpochDays(todayMillis.floorDiv(MILLIS_PER_DAY).toInt())
        val minimum = minValue?.let { dateRange(type, it)?.start }
        val maximum = maxValue?.let { dateRange(type, it)?.endInclusive }
        val clamped = when {
            minimum != null && selected < minimum -> minimum
            maximum != null && selected > maximum -> maximum
            else -> selected
        }
        return clamped.toUtcMillis()
    }

    fun initialTime(type: BrowserDateTimeInputType, value: String?): BrowserTimeOfDay? {
        if (!hasTime(type) || value == null) return null
        val time = if (type == BrowserDateTimeInputType.DateTimeLocal) {
            value.substringAfter('T', missingDelimiterValue = "")
        } else value
        return parseTime(time)
    }

    fun isSelectable(
        type: BrowserDateTimeInputType,
        utcMillis: Long,
        minValue: String?,
        maxValue: String?,
    ): Boolean {
        if (!hasDate(type)) return true
        val date = LocalDate.fromEpochDays(utcMillis.floorDiv(MILLIS_PER_DAY).toInt())
        val minimum = minValue?.let { dateRange(type, it)?.start }
        val maximum = maxValue?.let { dateRange(type, it)?.endInclusive }
        return (minimum == null || date >= minimum) && (maximum == null || date <= maximum)
    }

    fun isSelectableYear(
        type: BrowserDateTimeInputType,
        year: Int,
        minValue: String?,
        maxValue: String?,
    ): Boolean {
        if (!hasDate(type)) return true
        val minimum = minValue?.let { dateRange(type, it)?.start?.year }
        val maximum = maxValue?.let { dateRange(type, it)?.endInclusive?.year }
        return (minimum == null || year >= minimum) && (maximum == null || year <= maximum)
    }

    /** HTML value for the selection, or null when a required part is missing. */
    fun format(
        type: BrowserDateTimeInputType,
        dateMillis: Long?,
        time: BrowserTimeOfDay?,
    ): String? {
        val date = dateMillis?.let { LocalDate.fromEpochDays(it.floorDiv(MILLIS_PER_DAY).toInt()) }
        return when (type) {
            BrowserDateTimeInputType.Date -> date?.let(::formatDate)
            BrowserDateTimeInputType.Month -> date?.let { "${year(it.year)}-${two(it.monthNumber)}" }
            BrowserDateTimeInputType.Week -> date?.let(::formatWeek)
            BrowserDateTimeInputType.Time -> time?.let(::formatTime)
            BrowserDateTimeInputType.DateTimeLocal ->
                if (date == null || time == null) null else "${formatDate(date)}T${formatTime(time)}"
        }
    }

    /** First and last calendar day that [value] covers for [type]. */
    private fun dateRange(type: BrowserDateTimeInputType, value: String): ClosedRange<LocalDate>? =
        when (type) {
            BrowserDateTimeInputType.Date -> parseDate(value)?.let { it..it }
            BrowserDateTimeInputType.DateTimeLocal -> {
                val parts = value.split('T', ' ')
                if (parts.size != 2 || parseTime(parts[1]) == null) null
                else parseDate(parts[0])?.let { it..it }
            }
            BrowserDateTimeInputType.Month -> MONTH.matchEntire(value)?.let { match ->
                val (year, month) = match.destructured
                runCatching {
                    val first = LocalDate(year.toInt(), month.toInt(), 1)
                    first..first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
                }.getOrNull()
            }
            BrowserDateTimeInputType.Week -> WEEK.matchEntire(value)?.let { match ->
                val (year, week) = match.destructured
                val weekNumber = week.toInt()
                val monday = isoWeekOneMonday(year.toInt()).plus((weekNumber - 1) * 7, DateTimeUnit.DAY)
                val valid = weekNumber >= 1 && isoWeek(monday) == year.toInt() to weekNumber
                if (valid) monday..monday.plus(6, DateTimeUnit.DAY) else null
            }
            BrowserDateTimeInputType.Time -> null
        }

    private fun parseDate(value: String): LocalDate? = DATE.matchEntire(value)?.let { match ->
        val (year, month, day) = match.destructured
        runCatching { LocalDate(year.toInt(), month.toInt(), day.toInt()) }.getOrNull()
    }

    private fun parseTime(value: String): BrowserTimeOfDay? = TIME.matchEntire(value)?.let { match ->
        val hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].toInt()
        BrowserTimeOfDay(hour, minute).takeIf { hour in 0..23 && minute in 0..59 }
    }

    private fun formatDate(date: LocalDate): String =
        "${year(date.year)}-${two(date.monthNumber)}-${two(date.dayOfMonth)}"

    private fun formatTime(time: BrowserTimeOfDay): String = "${two(time.hour)}:${two(time.minute)}"

    private fun formatWeek(date: LocalDate): String {
        val (year, week) = isoWeek(date)
        return "${year(year)}-W${two(week)}"
    }

    private fun isoWeek(date: LocalDate): Pair<Int, Int> {
        val thursday = date.plus(DayOfWeek.THURSDAY.isoDayNumber - date.dayOfWeek.isoDayNumber, DateTimeUnit.DAY)
        return thursday.year to (thursday.dayOfYear - 1) / 7 + 1
    }

    private fun isoWeekOneMonday(year: Int): LocalDate {
        val january4 = LocalDate(year, 1, 4)
        return january4.minus(january4.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
    }

    private fun LocalDate.toUtcMillis(): Long = toEpochDays().toLong() * MILLIS_PER_DAY


    private fun two(value: Int): String = value.toString().padStart(2, '0')

    private fun year(value: Int): String = value.toString().padStart(4, '0')

    private val DATE = Regex("""(\d{4,6})-(\d{2})-(\d{2})""")
    private val MONTH = Regex("""(\d{4,6})-(\d{2})""")
    private val WEEK = Regex("""(\d{4,6})-W(\d{2})""")
    private val TIME = Regex("""(\d{2}):(\d{2})(?::\d{2}(?:\.\d{1,3})?)?""")
    private const val MILLIS_PER_DAY = 86_400_000L
    private const val MAX_VALUE_LENGTH = 64
}
