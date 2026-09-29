package com.example.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun TransactionDateTimePicker(
    selectedTimestamp: Long,
    onDateTimeSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Transaction Date & Time *"
) {
    val context = LocalContext.current
    val effectiveTimestamp = if (selectedTimestamp > 0L) selectedTimestamp else System.currentTimeMillis()

    val calendar = remember(effectiveTimestamp) {
        Calendar.getInstance().apply {
            timeInMillis = effectiveTimestamp
        }
    }

    val todayCal = Calendar.getInstance()
    val isToday = calendar.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) &&
            calendar.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR)

    val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val isYesterday = calendar.get(Calendar.YEAR) == yesterdayCal.get(Calendar.YEAR) &&
            calendar.get(Calendar.DAY_OF_YEAR) == yesterdayCal.get(Calendar.DAY_OF_YEAR)

    val isCustom = !isToday && !isYesterday

    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    val fullDateHeader = remember { SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()) }

    val dateDisplay = dateFormat.format(calendar.time)
    val timeDisplay = timeFormat.format(calendar.time)

    val showDatePicker = {
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                val newCal = Calendar.getInstance().apply {
                    timeInMillis = calendar.timeInMillis
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, dayOfMonth)
                }
                onDateTimeSelected(newCal.timeInMillis)
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    val showTimePicker = {
        val is24Hour = DateFormat.is24HourFormat(context)
        TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                val newCal = Calendar.getInstance().apply {
                    timeInMillis = calendar.timeInMillis
                    set(Calendar.HOUR_OF_DAY, hourOfDay)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                }
                onDateTimeSelected(newCal.timeInMillis)
            },
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
            is24Hour
        ).show()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Label & relative info
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            val tagText = when {
                isToday -> "Today"
                isYesterday -> "Yesterday"
                else -> fullDateHeader.format(calendar.time)
            }
            Text(
                text = tagText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Responsive Date & Time Picker Fields
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth < 300.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Date Field Box
                    DateTimePickerField(
                        icon = Icons.Default.CalendarToday,
                        caption = "Date",
                        value = dateDisplay,
                        onClick = showDatePicker,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "transaction_date_picker_field"
                    )

                    // Time Field Box
                    DateTimePickerField(
                        icon = Icons.Default.AccessTime,
                        caption = "Time",
                        value = timeDisplay,
                        onClick = showTimePicker,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "transaction_time_picker_field"
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Date Field Box (weighted 1.25x)
                    DateTimePickerField(
                        icon = Icons.Default.CalendarToday,
                        caption = "Date",
                        value = dateDisplay,
                        onClick = showDatePicker,
                        modifier = Modifier.weight(1.25f),
                        testTag = "transaction_date_picker_field"
                    )

                    // Time Field Box (weighted 1x)
                    DateTimePickerField(
                        icon = Icons.Default.AccessTime,
                        caption = "Time",
                        value = timeDisplay,
                        onClick = showTimePicker,
                        modifier = Modifier.weight(1f),
                        testTag = "transaction_time_picker_field"
                    )
                }
            }
        }

        // Quick-Select Shortcut Chips: Today, Yesterday, Custom
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // "Today" Chip
            ShortcutDateChip(
                text = "Today",
                isSelected = isToday,
                onClick = {
                    val now = Calendar.getInstance()
                    val newCal = Calendar.getInstance().apply {
                        timeInMillis = calendar.timeInMillis
                        set(Calendar.YEAR, now.get(Calendar.YEAR))
                        set(Calendar.MONTH, now.get(Calendar.MONTH))
                        set(Calendar.DAY_OF_MONTH, now.get(Calendar.DAY_OF_MONTH))
                    }
                    onDateTimeSelected(newCal.timeInMillis)
                },
                modifier = Modifier.weight(1f),
                testTag = "quick_chip_today"
            )

            // "Yesterday" Chip
            ShortcutDateChip(
                text = "Yesterday",
                isSelected = isYesterday,
                onClick = {
                    val yest = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
                    val newCal = Calendar.getInstance().apply {
                        timeInMillis = calendar.timeInMillis
                        set(Calendar.YEAR, yest.get(Calendar.YEAR))
                        set(Calendar.MONTH, yest.get(Calendar.MONTH))
                        set(Calendar.DAY_OF_MONTH, yest.get(Calendar.DAY_OF_MONTH))
                    }
                    onDateTimeSelected(newCal.timeInMillis)
                },
                modifier = Modifier.weight(1f),
                testTag = "quick_chip_yesterday"
            )

            // "Custom" Chip
            ShortcutDateChip(
                text = "Custom",
                isSelected = isCustom,
                onClick = showDatePicker,
                modifier = Modifier.weight(1f),
                testTag = "quick_chip_custom"
            )
        }
    }
}

@Composable
private fun DateTimePickerField(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    caption: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = caption,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = caption,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 12.sp
                )
                Text(
                    text = value,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ShortcutDateChip(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val chipBg = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }

    val chipBorder = if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }

    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = chipBg,
        border = chipBorder,
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier
                        .size(14.dp)
                        .padding(end = 4.dp)
                )
            }
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
