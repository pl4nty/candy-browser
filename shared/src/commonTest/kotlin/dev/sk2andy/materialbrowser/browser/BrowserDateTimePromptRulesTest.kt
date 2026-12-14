package dev.sk2andy.materialbrowser.browser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserDateTimePromptRulesTest {
    @Test
    fun dateRoundTripsThroughPickerMillis() {
        val millis = BrowserDateTimePromptRules.initialDateMillis(
            type = BrowserDateTimeInputType.Date,
            value = "2027-03-31",
            minValue = null,
            maxValue = null,
            todayMillis = 0,
        )

        assertEquals(DAY_2027_03_31, millis)
        assertEquals("2027-03-31", BrowserDateTimePromptRules.format(BrowserDateTimeInputType.Date, millis, null))
    }

    @Test
    fun emptyDateStartsTodayClampedIntoBounds() {
        val today = DAY_2027_03_31
        val clamped = BrowserDateTimePromptRules.initialDateMillis(
            type = BrowserDateTimeInputType.Date,
            value = "",
            minValue = "2027-04-01",
            maxValue = "2027-12-31",
            todayMillis = today + 5 * HOUR,
        )

        assertEquals(today + DAY, clamped)
        assertFalse(BrowserDateTimePromptRules.isSelectable(BrowserDateTimeInputType.Date, today, "2027-04-01", null))
        assertTrue(BrowserDateTimePromptRules.isSelectable(BrowserDateTimeInputType.Date, today + DAY, "2027-04-01", null))
        assertFalse(BrowserDateTimePromptRules.isSelectableYear(BrowserDateTimeInputType.Date, 2028, null, "2027-12-31"))
    }

    @Test
    fun monthAndWeekBoundsCoverWholePeriod() {
        assertTrue(
            BrowserDateTimePromptRules.isSelectable(BrowserDateTimeInputType.Month, DAY_2027_03_31, null, "2027-03"),
        )
        assertEquals("2027-03", BrowserDateTimePromptRules.format(BrowserDateTimeInputType.Month, DAY_2027_03_31, null))
        // 2027-03-31 is the Wednesday of ISO week 13.
        assertEquals("2027-W13", BrowserDateTimePromptRules.format(BrowserDateTimeInputType.Week, DAY_2027_03_31, null))
        assertTrue(
            BrowserDateTimePromptRules.isSelectable(BrowserDateTimeInputType.Week, DAY_2027_03_31, "2027-W13", "2027-W13"),
        )
        // 2027-01-01 is a Friday, so it belongs to 2026-W53.
        assertEquals(
            "2026-W53",
            BrowserDateTimePromptRules.format(BrowserDateTimeInputType.Week, DAY_2027_01_01, null),
        )
    }

    @Test
    fun timeAndDateTimeLocalUseHtmlFormats() {
        val time = BrowserTimeOfDay(hour = 7, minute = 5)

        assertEquals("07:05", BrowserDateTimePromptRules.format(BrowserDateTimeInputType.Time, null, time))
        assertEquals(
            "2027-03-31T07:05",
            BrowserDateTimePromptRules.format(BrowserDateTimeInputType.DateTimeLocal, DAY_2027_03_31, time),
        )
        assertNull(BrowserDateTimePromptRules.format(BrowserDateTimeInputType.DateTimeLocal, null, time))
        assertEquals(
            time,
            BrowserDateTimePromptRules.initialTime(BrowserDateTimeInputType.DateTimeLocal, "2027-03-31T07:05:30"),
        )
    }

    @Test
    fun sanitizedPromptKeepsOnlyParseableBoundsForDateTimeKind() {
        val prompt = BrowserWebPromptRules.sanitized(
            id = 1,
            tabId = "tab",
            kind = BrowserWebPromptKind.DateTime,
            title = null,
            message = null,
            defaultValue = "",
            dateTimeType = BrowserDateTimeInputType.Date,
            minValue = "2027-02-30",
            maxValue = " 2027-12-31 ",
        )

        assertEquals(BrowserDateTimeInputType.Date, prompt?.dateTimeType)
        assertNull(prompt?.minValue)
        assertEquals("2027-12-31", prompt?.maxValue)
        assertNull(
            BrowserWebPromptRules.sanitized(
                id = 2,
                tabId = "tab",
                kind = BrowserWebPromptKind.Text,
                title = null,
                message = null,
                defaultValue = null,
                dateTimeType = BrowserDateTimeInputType.Date,
            )?.dateTimeType,
        )
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        const val DAY_2027_01_01 = 20_819 * DAY
        const val DAY_2027_03_31 = 20_908 * DAY
    }
}
