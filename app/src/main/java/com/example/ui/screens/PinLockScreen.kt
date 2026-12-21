package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.utils.SecurityUtils
import kotlinx.coroutines.delay

@Composable
fun PinLockScreen(
    onVerified: () -> Unit
) {
    val context = LocalContext.current
    val limit = remember { SecurityUtils.getPinAttemptLimit(context) }
    var failedAttempts by remember { mutableStateOf(SecurityUtils.getFailedPinAttempts(context)) }
    var secondsRemaining by remember { mutableStateOf(SecurityUtils.getLockoutRemainingSeconds(context)) }
    var lockoutTrigger by remember { mutableStateOf(0) }

    var enteredPin by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    // If no valid PIN hash is configured, fail safe rather than falling back to a default PIN
    LaunchedEffect(Unit) {
        if (!SecurityUtils.isPinEnabled(context)) {
            onVerified()
        }
    }

    LaunchedEffect(lockoutTrigger) {
        while (true) {
            val remaining = SecurityUtils.getLockoutRemainingSeconds(context)
            secondsRemaining = remaining
            if (remaining > 0) {
                delay(1000)
            } else {
                failedAttempts = SecurityUtils.getFailedPinAttempts(context)
                break
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val isLockedOut = secondsRemaining > 0
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(
                    if (isLockedOut || isError) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = "App Locked",
                tint = if (isLockedOut || isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "SMART CASHBOOK",
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        val statusText = when {
            isLockedOut -> "Too many incorrect attempts!\nTry again in $secondsRemaining seconds"
            isError -> {
                if (limit > 0) {
                    if (failedAttempts >= limit) {
                        "Incorrect Security PIN. Try Again!\n(Next wrong attempt locks app)"
                    } else {
                        val remaining = limit - failedAttempts
                        "Incorrect Security PIN. Try Again!\n($remaining attempts left)"
                    }
                } else {
                    "Incorrect Security PIN. Try Again!"
                }
            }
            else -> "Enter 4-Digit Security PIN"
        }

        Text(
            text = statusText,
            color = if (isError || isLockedOut) MaterialTheme.colorScheme.error else Color.Gray,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 0 until 4) {
                val isFilled = i < enteredPin.length
                val dotColor = when {
                    isLockedOut || isError -> MaterialTheme.colorScheme.error
                    isFilled -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant
                }
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 280.dp)
        ) {
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("Clear", "0", "Delete")
            )

            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { digit ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 52.dp)
                                .aspectRatio(1.25f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    when (digit) {
                                        "Clear", "Delete" -> MaterialTheme.colorScheme.surface
                                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isLockedOut) 0.15f else 0.5f)
                                    }
                                )
                                .clickable(enabled = !isLockedOut) {
                                    if (isError) {
                                        isError = false
                                    }
                                    when (digit) {
                                        "Clear" -> enteredPin = ""
                                        "Delete" -> {
                                            if (enteredPin.isNotEmpty()) {
                                                enteredPin = enteredPin.dropLast(1)
                                            }
                                        }
                                        else -> {
                                            if (enteredPin.length < 4) {
                                                val nextPin = enteredPin + digit
                                                enteredPin = nextPin
                                                if (nextPin.length == 4) {
                                                    if (SecurityUtils.verifyAppPin(context, nextPin)) {
                                                        SecurityUtils.resetPinFailures(context)
                                                        onVerified()
                                                    } else {
                                                        val lockoutSecs = SecurityUtils.recordPinFailure(context)
                                                        failedAttempts = SecurityUtils.getFailedPinAttempts(context)
                                                        if (lockoutSecs > 0L) {
                                                            lockoutTrigger++
                                                            Toast.makeText(
                                                                context,
                                                                "Lockout active for $lockoutSecs seconds due to too many incorrect PIN attempts.",
                                                                Toast.LENGTH_LONG
                                                            ).show()
                                                        }
                                                        isError = true
                                                        enteredPin = ""
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = digit,
                                fontSize = if (digit.length > 1) 12.sp else 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = when (digit) {
                                    "Clear" -> MaterialTheme.colorScheme.outline.copy(alpha = if (isLockedOut) 0.3f else 1.0f)
                                    "Delete" -> MaterialTheme.colorScheme.error.copy(alpha = if (isLockedOut) 0.3f else 1.0f)
                                    else -> MaterialTheme.colorScheme.onBackground.copy(alpha = if (isLockedOut) 0.3f else 1.0f)
                                },
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}
