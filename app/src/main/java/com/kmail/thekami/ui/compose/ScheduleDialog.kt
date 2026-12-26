package com.kmail.thekami.ui.compose

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kmail.thekami.R
import java.util.Calendar
import java.util.TimeZone

private fun dayAt(daysFromToday: Int, hour: Int): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_YEAR, daysFromToday)
    set(Calendar.HOUR_OF_DAY, hour)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun nextMondayMorning(): Long {
    val cal = Calendar.getInstance()
    do {
        cal.add(Calendar.DAY_OF_YEAR, 1)
    } while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY)
    cal.set(Calendar.HOUR_OF_DAY, 8)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

/** Interprets the date picker's UTC day as a local calendar date, at the selected wall-clock time. */
private fun combine(dateUtcMillis: Long, hour: Int, minute: Int): Long {
    val picked = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = dateUtcMillis }
    val local = Calendar.getInstance().apply {
        set(picked.get(Calendar.YEAR), picked.get(Calendar.MONTH), picked.get(Calendar.DAY_OF_MONTH), hour, minute, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return local.timeInMillis
}

/** Quick choices first, then a date and a time of the person's own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleDialog(onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var past by rememberSaveable { mutableStateOf(false) }
    val pick: (Long) -> Unit = { at ->
        if (at <= System.currentTimeMillis()) past = true else onPick(at)
    }
    val dateState = rememberDatePickerState(initialSelectedDateMillis = System.currentTimeMillis())
    val timeState = rememberTimePickerState(
        initialHour = 8,
        initialMinute = 0,
        is24Hour = DateFormat.is24HourFormat(context),
    )

    when (step) {
        0 -> {
            val presets = remember {
                listOf(
                    R.string.schedule_in_hour to System.currentTimeMillis() + 3_600_000L,
                    R.string.schedule_tomorrow to dayAt(1, 8),
                    R.string.schedule_monday to nextMondayMorning(),
                )
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.schedule_title)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        presets.forEach { (label, at) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { pick(at) }.padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    DateUtils.formatDateTime(
                                        context, at,
                                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.schedule_custom),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().clickable { step = 1 }.padding(vertical = 12.dp),
                        )
                        Text(
                            stringResource(R.string.schedule_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        if (past) PastTimeMessage()
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
            )
        }
        1 -> DatePickerDialog(
            onDismissRequest = { step = 0; past = false },
            confirmButton = {
                TextButton(onClick = { step = 2 }, enabled = dateState.selectedDateMillis != null) {
                    Text(stringResource(R.string.schedule_next))
                }
            },
            dismissButton = { TextButton(onClick = { step = 0; past = false }) { Text(stringResource(R.string.schedule_back)) } },
        ) { DatePicker(state = dateState) }
        else -> AlertDialog(
            onDismissRequest = { step = 1; past = false },
            title = { Text(stringResource(R.string.schedule_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val config = androidx.compose.ui.platform.LocalConfiguration.current
                    if (config.screenHeightDp < 520 || config.screenWidthDp < 360) {
                        androidx.compose.material3.TimeInput(state = timeState)
                    } else TimePicker(state = timeState)
                    if (past) PastTimeMessage()
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { pick(combine(it, timeState.hour, timeState.minute)) }
                }) { Text(stringResource(R.string.schedule_confirm)) }
            },
            dismissButton = { TextButton(onClick = { step = 1; past = false }) { Text(stringResource(R.string.schedule_back)) } },
        )
    }
}

@Composable
private fun PastTimeMessage() {
    Text(stringResource(R.string.schedule_future_time), color = MaterialTheme.colorScheme.error)
}
