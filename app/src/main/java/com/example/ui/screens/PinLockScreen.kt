package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun PinLockScreen(
    onVerified: () -> Unit
) {
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("csc_prefs", Context.MODE_PRIVATE) }
    val correctPin = remember { sharedPrefs.getString("app_pin", "0000") ?: "0000" }

    // Read the user-defined limit. Default is 5.
    val limit = remember { sharedPrefs.getInt("pin_attempt_limit", 5) }
    var failedAttempts by remember { mutableStateOf(sharedPrefs.getInt("pin_failed_attempts", 0)) }
    var lockoutUntil by remember { mutableStateOf(sharedPrefs.getLong("pin_lockout_until", 0L)) }
    var secondsRemaining by remember { mutableStateOf(0L) }

    var enteredPin by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    // Run active countdown effect
    LaunchedEffect(lockoutUntil) {
        while (true) {
            val now = System.currentTimeMillis()
            if (now < lockoutUntil) {
                secondsRemaining = (lockoutUntil - now) / 1000 + 1
                delay(1000)
            } else {
                secondsRemaining = 0
                if (failedAttempts >= limit && limit > 0) {
                    sharedPrefs.edit().putInt("pin_failed_attempts", 0).apply()
                    failedAttempts = 0
                }
                break
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // App Lock Icon Banner
        val isLockedOut = secondsRemaining > 0
        Box(
            modifier = Modifier
                .size(72.dp)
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
                modifier = Modifier.size(36.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "SMART CASHBOOK",
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = MaterialTheme.colorScheme.onBackground
        )

        val statusText = when {
            isLockedOut -> "Too many incorrect attempts!\nTry again in $secondsRemaining seconds"
            isError -> {
                if (limit > 0) {
                    val remaining = (limit - failedAttempts).coerceAtLeast(0)
                    "Incorrect Security PIN. Try Again!\n($remaining attempts left)"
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

        Spacer(modifier = Modifier.height(32.dp))

        // PIN Dot Indicators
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

        Spacer(modifier = Modifier.height(48.dp))

        // On-Screen Grid Keypad
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 280.dp)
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { digit ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.2f)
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
                                                    if (nextPin == correctPin) {
                                                        sharedPrefs.edit()
                                                            .putInt("pin_failed_attempts", 0)
                                                            .putLong("pin_lockout_until", 0L)
                                                            .apply()
                                                        onVerified()
                                                    } else {
                                                        val newFailed = failedAttempts + 1
                                                        failedAttempts = newFailed
                                                        sharedPrefs.edit().putInt("pin_failed_attempts", newFailed).apply()
                                                        
                                                        if (limit > 0 && newFailed >= limit) {
                                                            val lockoutUntilMs = System.currentTimeMillis() + 30 * 1000L
                                                            lockoutUntil = lockoutUntilMs
                                                            sharedPrefs.edit().putLong("pin_lockout_until", lockoutUntilMs).apply()
                                                            Toast.makeText(context, "Lockout active for 30 seconds due to too many incorrect PIN attempts.", Toast.LENGTH_LONG).show()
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
                                fontSize = if (digit.length > 1) 13.sp else 20.sp,
                                fontWeight = FontWeight.Bold,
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
