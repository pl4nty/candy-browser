package dev.sk2andy.materialbrowser.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.sk2andy.materialbrowser.R
import dev.sk2andy.materialbrowser.browser.BrowserDateTimeInputType
import dev.sk2andy.materialbrowser.browser.BrowserDateTimePromptRules
import dev.sk2andy.materialbrowser.browser.BrowserTimeOfDay
import dev.sk2andy.materialbrowser.browser.BrowserWebPrompt
import java.time.LocalDate

/**
 * Native picker for HTML date, month, week, time and datetime-local inputs.
 *
 * Confirming returns the HTML-formatted value; Clear returns an empty value so the page can reset
 * the field, matching other Android browsers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserDateTimePromptDialog(
    prompt: BrowserWebPrompt,
    type: BrowserDateTimeInputType,
    onConfirm: (String?) -> Unit,
    onCancel: () -> Unit,
) {
    var selectedDateMillis by rememberSaveable(prompt.id) { mutableStateOf<Long?>(null) }
    val showDate = BrowserDateTimePromptRules.hasDate(type) && selectedDateMillis == null
    if (showDate) {
        val initialMillis = remember(prompt.id) {
            BrowserDateTimePromptRules.initialDateMillis(
                type = type,
                value = prompt.defaultValue,
                minValue = prompt.minValue,
                maxValue = prompt.maxValue,
                todayMillis = LocalDate.now().toEpochDay() * MILLIS_PER_DAY,
            )
        }
        val selectableDates = remember(prompt.id) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    BrowserDateTimePromptRules.isSelectable(type, utcTimeMillis, prompt.minValue, prompt.maxValue)

                override fun isSelectableYear(year: Int): Boolean =
                    BrowserDateTimePromptRules.isSelectableYear(type, year, prompt.minValue, prompt.maxValue)
            }
        }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = selectableDates,
        )
        DatePickerDialog(
            onDismissRequest = onCancel,
            modifier = Modifier.testTag(BrowserWebPromptTestTags.Dialog),
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        val millis = state.selectedDateMillis ?: return@TextButton
                        if (BrowserDateTimePromptRules.hasTime(type)) {
                            selectedDateMillis = millis
                        } else {
                            onConfirm(BrowserDateTimePromptRules.format(type, millis, null))
                        }
                    },
                    modifier = Modifier.testTag(BrowserWebPromptTestTags.Confirm),
                ) {
                    Text(stringResource(R.string.web_prompt_ok))
                }
            },
            dismissButton = {
                DateTimePromptDismissButtons(onClear = { onConfirm("") }, onCancel = onCancel)
            },
        ) {
            DatePicker(
                state = state,
                modifier = Modifier.testTag(BrowserWebPromptTestTags.DatePicker),
                title = null,
            )
        }
        return
    }
    val context = LocalContext.current
    val initialTime = remember(prompt.id) {
        BrowserDateTimePromptRules.initialTime(type, prompt.defaultValue) ?: BrowserTimeOfDay(12, 0)
    }
    val state = rememberTimePickerState(
        initialHour = initialTime.hour,
        initialMinute = initialTime.minute,
        is24Hour = DateFormat.is24HourFormat(context),
    )
    AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.testTag(BrowserWebPromptTestTags.Dialog),
        text = {
            TimePicker(state = state, modifier = Modifier.testTag(BrowserWebPromptTestTags.TimePicker))
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        BrowserDateTimePromptRules.format(
                            type,
                            selectedDateMillis,
                            BrowserTimeOfDay(state.hour, state.minute),
                        ),
                    )
                },
                modifier = Modifier.testTag(BrowserWebPromptTestTags.Confirm),
            ) {
                Text(stringResource(R.string.web_prompt_ok))
            }
        },
        dismissButton = {
            DateTimePromptDismissButtons(onClear = { onConfirm("") }, onCancel = onCancel)
        },
    )
}

@Composable
private fun DateTimePromptDismissButtons(onClear: () -> Unit, onCancel: () -> Unit) {
    Row {
        TextButton(onClick = onClear, modifier = Modifier.testTag(BrowserWebPromptTestTags.Clear)) {
            Text(stringResource(R.string.web_prompt_clear))
        }
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}

private const val MILLIS_PER_DAY = 86_400_000L
