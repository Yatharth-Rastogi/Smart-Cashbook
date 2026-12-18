package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.*

// Data class representing a denomination row
data class Denomination(
    val value: Int,
    val isNote: Boolean,
    val color: Color,
    val label: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashCounterDialog(
    onDismiss: () -> Unit,
    onApply: ((Double) -> Unit)? = null
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)

    // Standard Indian Rupee Denominations
    val denominations: List<Denomination> = remember {
        listOf(
            Denomination(2000, true, Color(0xFFD8B4FE), "₹2000 (Pink)"),
            Denomination(500, true, Color(0xFFFEF08A), "₹500 (Stone Grey/Yellow)"),
            Denomination(200, true, Color(0xFFFED7AA), "₹200 (Bright Orange)"),
            Denomination(100, true, Color(0xFFBFDBFE), "₹100 (Lavender Blue)"),
            Denomination(50, true, Color(0xFF99F6E4), "₹50 (Teal)"),
            Denomination(20, true, Color(0xFFFCA5A5), "₹20 (Red/Yellowish Green)"),
            Denomination(10, true, Color(0xFFEDE9FE), "₹10 (Chocolate Brown)"),
            Denomination(5, false, Color(0xFFE2E8F0), "₹5 Coin"),
            Denomination(2, false, Color(0xFFE2E8F0), "₹2 Coin"),
            Denomination(1, false, Color(0xFFE2E8F0), "₹1 Coin")
        )
    }

    val focusRequesters = remember { denominations.map { FocusRequester() } }

    // Map to hold notes count state
    val counts = remember { mutableStateMapOf<Int, String>().apply {
        denominations.forEach { put(it.value, "") }
    } }

    // Computations
    val totalAmount = denominations.sumOf { denom ->
        val count = counts[denom.value]?.toLongOrNull() ?: 0L
        denom.value.toLong() * count
    }

    val totalNotesCount = denominations.sumOf { denom ->
        counts[denom.value]?.toLongOrNull() ?: 0L
    }

    val amountInWords = remember(totalAmount) {
        if (totalAmount > 0) convertToIndianWords(totalAmount) else "Zero Rupees Only"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 520.dp)
                .fillMaxHeight(0.88f)
                .heightIn(max = 780.dp)
                .imePadding()
                .clip(RoundedCornerShape(24.dp))
                .border(
                    width = 1.dp,
                    color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0),
                    shape = RoundedCornerShape(24.dp)
                ),
            color = if (isDark) Color(0xFF0B111E) else Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f), shape = CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Calculate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Cash Denomination Counter",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                "Quickly count cash and copy breakdown",
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Premium Sticky Summary Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF141D2F) else Color(0xFFF1F5F9)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(4.dp, shape = RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "TOTAL AMOUNT",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "₹${String.format(Locale.getDefault(), "%,d", totalAmount)}",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (totalAmount > 0) Color(0xFF10B981) else MaterialTheme.colorScheme.onBackground
                                )
                            }

                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isDark) Color(0xFF1E293B) else Color.White
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        "TOTAL ITEMS",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                    Text(
                                        "$totalNotesCount",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Convert total amount to words (In Indian Numbering System)
                        Text(
                            text = amountInWords,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Start,
                            lineHeight = 15.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isDark) Color(0xFF1E283C).copy(alpha = 0.5f) else Color.White,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isDark) Color(0xFF26354E) else Color(0xFFE2E8F0),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable Denominations List
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    denominations.forEachIndexed { index, denom ->
                        val isLast = index == denominations.lastIndex
                        val currentText = counts[denom.value] ?: ""
                        val rowSubtotal = denom.value.toLong() * (currentText.toLongOrNull() ?: 0L)

                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isDark) Color(0xFF0F1624) else Color(0xFFF8FAFC)
                            ),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isDark) Color(0xFF1F293D) else Color(0xFFEDF2F7)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                val isNarrowRow = maxWidth < 305.dp

                                val badgeContent: @Composable (Modifier) -> Unit = { badgeModifier ->
                                    Box(
                                        modifier = badgeModifier
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(denom.color.copy(alpha = 0.2f))
                                            .border(1.dp, denom.color, RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "₹${denom.value}",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            color = if (isDark) denom.color else Color(0xFF1E293B)
                                        )
                                    }
                                }

                                val stepperContent: @Composable () -> Unit = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(if (isDark) Color(0xFF1E293B) else Color.White)
                                                .border(1.dp, if (isDark) Color(0xFF2D3748) else Color(0xFFE2E8F0), CircleShape)
                                                .clickable {
                                                    val currentVal = currentText.toIntOrNull() ?: 0
                                                    if (currentVal > 0) {
                                                        counts[denom.value] = if (currentVal - 1 == 0) "" else (currentVal - 1).toString()
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Remove,
                                                contentDescription = "Decrease",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .width(54.dp)
                                                .height(36.dp)
                                                .background(
                                                    color = if (isDark) Color(0xFF1E283C) else Color(0xFFF1F5F9),
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isDark) Color(0xFF2D3748) else Color(0xFFCBD5E1),
                                                    shape = RoundedCornerShape(8.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            androidx.compose.foundation.text.BasicTextField(
                                                value = currentText,
                                                onValueChange = { newVal: String ->
                                                    if (newVal.all { char -> char.isDigit() }) {
                                                        counts[denom.value] = newVal
                                                    }
                                                },
                                                textStyle = androidx.compose.ui.text.TextStyle(
                                                    textAlign = TextAlign.Center,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 15.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                ),
                                                keyboardOptions = KeyboardOptions(
                                                    keyboardType = KeyboardType.Number,
                                                    imeAction = if (isLast) ImeAction.Done else ImeAction.Next
                                                ),
                                                keyboardActions = KeyboardActions(
                                                    onNext = {
                                                        if (index + 1 < focusRequesters.size) {
                                                            focusRequesters[index + 1].requestFocus()
                                                        } else {
                                                            focusManager.clearFocus()
                                                        }
                                                    },
                                                    onDone = { focusManager.clearFocus() }
                                                ),
                                                singleLine = true,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 4.dp)
                                                    .focusRequester(focusRequesters[index]),
                                                decorationBox = { innerTextField ->
                                                    if (currentText.isEmpty()) {
                                                        Text(
                                                            text = "0",
                                                            textAlign = TextAlign.Center,
                                                            style = androidx.compose.ui.text.TextStyle(
                                                                textAlign = TextAlign.Center,
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 15.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                                            ),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                    innerTextField()
                                                }
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(if (isDark) Color(0xFF1E293B) else Color.White)
                                                .border(1.dp, if (isDark) Color(0xFF2D3748) else Color(0xFFE2E8F0), CircleShape)
                                                .clickable {
                                                    val currentVal = currentText.toIntOrNull() ?: 0
                                                    counts[denom.value] = (currentVal + 1).toString()
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = "Increase",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }

                                val subtotalContent: @Composable (Modifier) -> Unit = { subMod ->
                                    Column(
                                        modifier = subMod,
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        Text(
                                            "Subtotal",
                                            fontSize = 8.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                        Text(
                                            "₹${String.format(Locale.getDefault(), "%,d", rowSubtotal)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (rowSubtotal > 0) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                if (isNarrowRow) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            badgeContent(Modifier.width(72.dp))
                                            subtotalContent(Modifier.weight(1f))
                                        }
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            stepperContent()
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        badgeContent(Modifier.width(60.dp))
                                        stepperContent()
                                        subtotalContent(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Bottom Action Buttons using responsive adaptive container
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isCompactWidth = maxWidth < 400.dp
                    val buttonPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    if (isCompactWidth) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        denominations.forEach { counts[it.value] = "" }
                                        Toast.makeText(context, "Cleared cash counter", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = buttonPadding,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Clear", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                Button(
                                    onClick = {
                                        val breakdown = generateBreakdownText(totalAmount, totalNotesCount, denominations, counts)
                                        clipboardManager.setText(AnnotatedString(breakdown))
                                        Toast.makeText(context, "Breakdown copied to clipboard!", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFF64748B)
                                    ),
                                    modifier = Modifier.weight(1f),
                                    contentPadding = buttonPadding,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy Info", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            if (onApply != null) {
                                Button(
                                    onClick = {
                                        onApply(totalAmount.toDouble())
                                        onDismiss()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = buttonPadding,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Apply Sum", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                Button(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = buttonPadding,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Close", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    denominations.forEach { counts[it.value] = "" }
                                    Toast.makeText(context, "Cleared cash counter", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(0.9f),
                                contentPadding = buttonPadding,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            Button(
                                onClick = {
                                    val breakdown = generateBreakdownText(totalAmount, totalNotesCount, denominations, counts)
                                    clipboardManager.setText(AnnotatedString(breakdown))
                                    Toast.makeText(context, "Breakdown copied to clipboard!", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFF64748B)
                                ),
                                modifier = Modifier.weight(1f),
                                contentPadding = buttonPadding,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Info", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            if (onApply != null) {
                                Button(
                                    onClick = {
                                        onApply(totalAmount.toDouble())
                                        onDismiss()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1.3f),
                                    contentPadding = buttonPadding,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Apply Sum", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            } else {
                                Button(
                                    onClick = onDismiss,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.weight(1.1f),
                                    contentPadding = buttonPadding,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text("Close", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Generates WhatsApp/shareable cash list breakdown text
private fun generateBreakdownText(
    totalAmount: Long,
    totalNotesCount: Long,
    denominations: List<Denomination>,
    counts: Map<Int, String>
): String {
    val sb = StringBuilder()
    sb.append("📊 *CASH DENOMINATION REPORT*\n")
    sb.append("-----------------------------\n")
    denominations.forEach { denom ->
        val cnt = counts[denom.value]?.toLongOrNull() ?: 0L
        if (cnt > 0) {
            val sub = denom.value * cnt
            sb.append("₹${denom.value} x $cnt = ₹$sub\n")
        }
    }
    sb.append("-----------------------------\n")
    sb.append("*Total Notes/Coins:* $totalNotesCount\n")
    sb.append("*Total Cash Amount:* ₹$totalAmount\n")
    sb.append("*In Words:* ${convertToIndianWords(totalAmount)}\n")
    sb.append("-----------------------------\n")
    sb.append("Generated via Smart Cashbook App")
    return sb.toString()
}

// Converts long number into Indian words numbering system (Rupees)
fun convertToIndianWords(amount: Long): String {
    if (amount == 0L) return "Zero Rupees Only"

    val units = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten",
        "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen"
    )
    val tens = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    fun translateLessThanThousand(number: Int): String {
        var n = number
        var str = ""
        if (n >= 100) {
            str += units[n / 100] + " Hundred "
            n %= 100
        }
        if (n > 0) {
            if (str.isNotEmpty()) {
                str += "and "
            }
            if (n < 20) {
                str += units[n]
            } else {
                str += tens[n / 10]
                if (n % 10 > 0) {
                    str += " " + units[n % 10]
                }
            }
        }
        return str.trim()
    }

    var temp = amount
    var word = ""

    val crore = temp / 10000000L
    temp %= 10000000L

    val lakh = temp / 100000L
    temp %= 100000L

    val thousand = temp / 1000L
    temp %= 1000L

    val remaining = temp.toInt()

    if (crore > 0) {
        word += translateLessThanThousand(crore.toInt()) + " Crore "
    }
    if (lakh > 0) {
        word += translateLessThanThousand(lakh.toInt()) + " Lakh "
    }
    if (thousand > 0) {
        word += translateLessThanThousand(thousand.toInt()) + " Thousand "
    }
    if (remaining > 0) {
        word += translateLessThanThousand(remaining)
    }

    return "${word.trim()} Rupees Only"
}
