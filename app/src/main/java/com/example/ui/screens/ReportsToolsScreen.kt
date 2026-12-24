package com.example.ui.screens

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.res.painterResource
import android.util.Log
import com.example.R
import androidx.core.content.FileProvider
import com.example.ui.viewmodel.CscViewModel
import com.example.ui.viewmodel.SignOutState
import com.example.utils.AuthHelper
import com.example.utils.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsToolsScreen(
    viewModel: CscViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val isPinEnabled by viewModel.isPinEnabled.collectAsState()
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showVerifyDisablePinDialog by remember { mutableStateOf(false) }
    var showLimitSelector by remember { mutableStateOf(false) }
    var pinAttemptLimit by remember { mutableStateOf(SecurityUtils.getPinAttemptLimit(context)) }
    var showClearDataConfirmDialog by remember { mutableStateOf(false) }
    var showDeletionCountdownDialog by remember { mutableStateOf(false) }
    var countdownSeconds by remember { mutableStateOf(5) }

    val isLoggedIn by viewModel.isLoggedIn.collectAsState()
    val currentUserEmail by viewModel.currentUserEmail.collectAsState()
    val syncStatus by viewModel.syncStatus.collectAsState()
    val lastSyncTime by viewModel.lastSyncTime.collectAsState()
    val signOutState by viewModel.signOutState.collectAsState()
    val lastBackupNotice by viewModel.lastBackupNotice.collectAsState()

    var showConfigWarningDialog by remember { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }

    // Backup File Restore Selector Launcher with strict 10 MB size guard
    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val contentResolver = context.contentResolver
                    val declaredLength = runCatching {
                        contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                    }.getOrNull() ?: -1L
                    if (declaredLength > SecurityUtils.MAX_LOCAL_BACKUP_BYTES) {
                        Toast.makeText(context, "Backup file exceeds 10 MB safety limit.", Toast.LENGTH_LONG).show()
                        return@launch
                    }

                    val readResult: Pair<Boolean, String?> = withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.use { stream ->
                            val buffer = ByteArray(8192)
                            val out = ByteArrayOutputStream()
                            var total = 0
                            while (true) {
                                val read = stream.read(buffer)
                                if (read == -1) break
                                total += read
                                if (total > SecurityUtils.MAX_LOCAL_BACKUP_BYTES) {
                                    return@use true to null
                                }
                                out.write(buffer, 0, read)
                            }
                            false to out.toString(Charsets.UTF_8.name())
                        } ?: (false to null)
                    }

                    if (readResult.first) {
                        Toast.makeText(context, "Backup file exceeds 10 MB safety limit.", Toast.LENGTH_LONG).show()
                        return@launch
                    }

                    val jsonContent = readResult.second
                    if (!jsonContent.isNullOrBlank()) {
                        val success = viewModel.restoreBackup(jsonContent)
                        if (success) {
                            Toast.makeText(context, "Backup Restored Successfully!", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(context, "Invalid Backup File Format.", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Toast.makeText(context, "Selected file is empty.", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Log.e("ReportsToolsScreen", "Failed to parse backup file", e)
                    Toast.makeText(context, "Failed to read backup file.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LaunchedEffect(showDeletionCountdownDialog) {
        if (showDeletionCountdownDialog) {
            countdownSeconds = 5
            while (countdownSeconds > 0) {
                kotlinx.coroutines.delay(1000L)
                countdownSeconds--
            }
            viewModel.clearAllData()
            showDeletionCountdownDialog = false
            Toast.makeText(context, "All data and templates have been cleared.", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
                Text(
                    text = "Settings & Reports",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.primary
                )

                // SECTION 1: USER PROFILE & CUSTOM USERNAME
                val userName by viewModel.userDisplayName.collectAsState()
                var customNameInput by remember(userName) { mutableStateOf(userName.take(30)) }
                var isEditingName by remember { mutableStateOf(false) }
                var nameExceededLimit by remember { mutableStateOf(false) }

                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (userName.equals("Admin", ignoreCase = true)) "A" else userName.trim().firstOrNull()?.toString()?.uppercase() ?: "A",
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "User Profile",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Customize your displayed name in the app",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            
                            IconButton(
                                onClick = {
                                    isEditingName = !isEditingName
                                    if (isEditingName) {
                                        customNameInput = userName.take(30)
                                        nameExceededLimit = false
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isEditingName) Icons.Default.Close else Icons.Default.Edit,
                                    contentDescription = "Edit Name",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (isEditingName) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val handleSaveCustomName = {
                                    val trimmed = customNameInput.trim().take(30)
                                    if (trimmed.isNotEmpty()) {
                                        viewModel.setDisplayName(trimmed)
                                        isEditingName = false
                                        nameExceededLimit = false
                                        Toast.makeText(context, "Username updated to $trimmed!", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Username cannot be empty!", Toast.LENGTH_SHORT).show()
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = customNameInput,
                                        onValueChange = { input ->
                                            if (input.length > 30) {
                                                customNameInput = input.take(30)
                                                nameExceededLimit = true
                                            } else {
                                                customNameInput = input
                                                nameExceededLimit = false
                                            }
                                        },
                                        label = { Text("Display Name") },
                                        singleLine = true,
                                        maxLines = 1,
                                        isError = nameExceededLimit,
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 52.dp)
                                            .testTag("custom_name_input"),
                                        textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = {
                                            focusManager.clearFocus()
                                            handleSaveCustomName()
                                        }),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = if (nameExceededLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                            unfocusedBorderColor = if (nameExceededLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                                        )
                                    )
                                    Button(
                                        onClick = handleSaveCustomName,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                        modifier = Modifier.testTag("save_custom_name_button")
                                    ) {
                                        Text("Save", maxLines = 1)
                                    }
                                }
                                
                                // Inline character count and error validation
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (nameExceededLimit) {
                                        Text(
                                            text = "Name must be 30 characters or fewer",
                                            color = MaterialTheme.colorScheme.error,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                    Text(
                                        text = "${customNameInput.length}/30",
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        color = if (nameExceededLimit || customNameInput.length >= 30) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 4.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "Current Name",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = userName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                
                                Text(
                                    text = "Status: ${if (userName.equals("Admin", ignoreCase = true)) "Guest Admin" else "Active User"}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .widthIn(max = 155.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }


        // SECTION 2: GMAIL CLOUD SYNC & RECOVERY
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Gmail Account Cloud Sync",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                
                Text(
                    text = "Sync your ledger transactions, clients list, and rates securely under your registered Gmail account. If you accidentally delete the app, you can restore all data instantly on sign-in.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                if (!isLoggedIn) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "🔒 Auto-Recovery Inactive",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                "Sign in securely with your Google Account to enable real-time database backups and restore your data anytime.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
 
                    Button(
                        onClick = {
                            if (isSigningIn) return@Button
                            val webClientId = AuthHelper.resolveWebClientId(context)
                            if (webClientId.isEmpty()) {
                                showConfigWarningDialog = true
                            } else {
                                isSigningIn = true
                                AuthHelper.signInWithGoogle(
                                    context = context,
                                    scope = coroutineScope,
                                    onSignInWithToken = { idToken, displayName, userEmail ->
                                        val appCtx = context.applicationContext
                                        viewModel.completeGoogleSignIn(idToken, displayName, userEmail) { success, message, isReturningUser, restoreMsg ->
                                            isSigningIn = false
                                            if (success) {
                                                val greeting = if (isReturningUser) {
                                                    "Welcome back, $displayName!"
                                                } else {
                                                    "Welcome, $displayName!"
                                                }
                                                Toast.makeText(appCtx, greeting, Toast.LENGTH_SHORT).show()
                                                if (!restoreMsg.isNullOrBlank()) {
                                                    Toast.makeText(appCtx, "Sync Restore check: $restoreMsg", Toast.LENGTH_LONG).show()
                                                }
                                            } else {
                                                Toast.makeText(appCtx, "Google authentication failed: $message", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    onCancelled = {
                                        isSigningIn = false
                                        Toast.makeText(context, "Google sign-in cancelled.", Toast.LENGTH_SHORT).show()
                                    },
                                    onError = { errorMsg ->
                                        isSigningIn = false
                                        if (errorMsg == "UNCONFIGURED") {
                                            showConfigWarningDialog = true
                                        } else {
                                            Toast.makeText(context, errorMsg, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                )
                            }
                        },
                        enabled = !isSigningIn,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isSigningIn) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Signing In...",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_google_logo),
                                contentDescription = "Google Logo",
                                modifier = Modifier.size(18.dp),
                                tint = Color.Unspecified
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Sign In with Google",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connected Gmail ID",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = currentUserEmail ?: "Unknown Account",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            val isBackingUpForSignOut = signOutState is SignOutState.BackingUp
                            TextButton(
                                onClick = {
                                    viewModel.signOutFromCloud()
                                },
                                enabled = !isBackingUpForSignOut,
                                modifier = Modifier.testTag("sign_out_button")
                            ) {
                                if (isBackingUpForSignOut) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Backing Up...",
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text("Sign Out", fontSize = 12.sp, maxLines = 1, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }

                        // Last Sync Status
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Sync Status: $syncStatus",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = lastSyncTime?.let {
                                        "Last Synced: " + SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(it))
                                    } ?: "Never Synced to Cloud",
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val isSyncIssue = syncStatus.contains("offline", ignoreCase = true) ||
                                syncStatus.contains("failed", ignoreCase = true) ||
                                syncStatus.contains("timed out", ignoreCase = true)
                            Icon(
                                imageVector = if (isSyncIssue) Icons.Default.Warning else Icons.Default.CheckCircle,
                                contentDescription = if (isSyncIssue) "Cloud sync unavailable" else "Cloud sync status",
                                tint = when {
                                    isSyncIssue -> MaterialTheme.colorScheme.error
                                    lastSyncTime != null -> Color(0xFF10B981)
                                    else -> MaterialTheme.colorScheme.outline
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (!lastBackupNotice.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(10.dp)
                                    .testTag("cloud_backup_notice")
                            ) {
                                Text(
                                    text = lastBackupNotice.orEmpty(),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }

                        Text(
                            text = "Cloud backups are automatically updated in the background whenever you add, edit, or delete transactions or service rates.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        Button(
                            onClick = {
                                viewModel.restoreFromCloud { success, message ->
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore Data from Cloud", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // SECTION 3: OFFLINE BACKUP SYSTEM
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Offline Backup & Recovery", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Text(
                    "Back up all your business data into a single file to keep safe. Share it to your Google Drive, email, or a helper's phone.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val stackVertically = maxWidth < 290.dp
                    val backupContentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)

                    val exportAction: () -> Unit = {
                        coroutineScope.launch {
                            try {
                                val json = viewModel.getBackupJson()
                                val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                                val filename = SecurityUtils.sanitizeFileName("SmartCashbook_Backup_${sdf.format(Date())}.json")
                                val cacheFile = SecurityUtils.resolveSafeChildFile(context.cacheDir, filename)
                                    ?: throw IllegalStateException("Invalid backup file path")
                                withContext(Dispatchers.IO) {
                                    cacheFile.writeText(json)
                                }
                                shareFile(context, cacheFile, "application/json")
                            } catch (e: Exception) {
                                Log.e("ReportsToolsScreen", "Offline backup failed", e)
                                Toast.makeText(context, "Backup Failed.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    if (stackVertically) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = exportAction,
                                contentPadding = backupContentPadding,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Backup DB File", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { restoreBackupLauncher.launch("*/*") },
                                contentPadding = backupContentPadding,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Restore DB File", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = exportAction,
                                contentPadding = backupContentPadding,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Backup DB File", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = { restoreBackupLauncher.launch("*/*") },
                                contentPadding = backupContentPadding,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Restore DB File", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // SECTION 4: APP THEME PREFERENCE
        val currentTheme by viewModel.appTheme.collectAsState()
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("App Theme Mode", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Text(
                    "Choose your default app appearance: Dark, Light, or follow your system/device setting.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Beautiful responsive premium segment selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            color = if (MaterialTheme.colorScheme.background == Color(0xFF090D16)) Color(0xFF0F1420) else Color(0xFFF1F5F9),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .border(
                            width = 1.dp,
                            color = if (MaterialTheme.colorScheme.background == Color(0xFF090D16)) Color(0xFF1E283E) else Color(0xFFE2E8F0),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(4.dp)
                ) {
                    val themeOptions = listOf(
                        "light" to "Light",
                        "dark" to "Dark",
                        "device" to "System"
                    )
                    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
                    val activeBgColor = if (isDark) Color(0xFF1E293B) else Color.White
                    val activeContentColor = if (isDark) Color.White else Color(0xFF0F172A)
                    val inactiveContentColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

                    themeOptions.forEach { (themeKey, label) ->
                        val isSelected = currentTheme == themeKey
                        val icon = when (themeKey) {
                            "light" -> Icons.Default.LightMode
                            "dark" -> Icons.Default.DarkMode
                            else -> Icons.Default.Smartphone
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .defaultMinSize(minHeight = 42.dp)
                                .shadow(
                                    elevation = if (isSelected) 2.dp else 0.dp,
                                    shape = RoundedCornerShape(8.dp),
                                    clip = true
                                )
                                .background(if (isSelected) activeBgColor else Color.Transparent)
                                .clickable { viewModel.updateAppTheme(themeKey) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = if (isSelected) activeContentColor else inactiveContentColor
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) activeContentColor else inactiveContentColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // SECTION 5: SECURITY SETTINGS (APP PIN LOCK)
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Security App Lock", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Text(
                    "Secure Smart CashBook from unauthorized helper access or visitors using a 4-digit security PIN.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPinEnabled) "🔒 PIN Lock Is ENABLED" else "🔓 PIN Lock Is DISABLED",
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )

                    Switch(
                        checked = isPinEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                showPinSetupDialog = true
                            } else {
                                showVerifyDisablePinDialog = true
                            }
                        }
                    )
                }

                if (isPinEnabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showLimitSelector = true }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "PIN Attempt Limit",
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp
                            )
                            Text(
                                "App will lock temporarily if limit is exceeded",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (pinAttemptLimit <= 0) "No Limit" else "$pinAttemptLimit Attempts",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                Icons.Default.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // SECTION 6: CLEAR ALL DATA (DANGER ZONE)
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Danger Zone", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.error)
                }
                Text(
                    "Permanently clear all ledger transactions, daily entries, and templates from the application. This action cannot be undone.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Button(
                    onClick = { showClearDataConfirmDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear All Data", fontSize = 14.sp)
                }
            }
        }
        } // close Column(padding=16.dp)
    } // close outer Column(fillMaxSize)

    // PIN Setup Dialog
    if (showPinSetupDialog) {
        val confirmPinFocusRequester = remember { FocusRequester() }
        var pinInput by remember { mutableStateOf("") }
        var confirmPinInput by remember { mutableStateOf("") }

        val handleEnablePin = {
            val isFourDigits = pinInput.length == 4 && pinInput.all { it.isDigit() }
            if (isFourDigits && pinInput == confirmPinInput) {
                SecurityUtils.setPin(context, pinInput)
                viewModel.refreshPinEnabledState()
                showPinSetupDialog = false
                Toast.makeText(context, "Security PIN Enabled!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "PINs must match and contain 4 digits.", Toast.LENGTH_SHORT).show()
            }
        }

        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text("Setup Security PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Set a strong 4-digit PIN to secure application data on launch.", fontSize = 12.sp, color = Color.Gray)
                    
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) pinInput = it },
                        label = { Text("Enter 4-Digit PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { confirmPinFocusRequester.requestFocus() }),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                        textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) confirmPinInput = it },
                        label = { Text("Confirm PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            handleEnablePin()
                        }),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .focusRequester(confirmPinFocusRequester),
                        textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = handleEnablePin,
                    enabled = pinInput.length == 4 && confirmPinInput.length == 4
                ) {
                    Text("Enable Lock")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinSetupDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Verify Current PIN Before Disabling App Lock
    if (showVerifyDisablePinDialog) {
        var currentPinInput by remember { mutableStateOf("") }
        var pinErrorMsg by remember { mutableStateOf<String?>(null) }

        val handleConfirmDisable = {
            val lockoutSecs = SecurityUtils.getLockoutRemainingSeconds(context)
            if (lockoutSecs > 0) {
                pinErrorMsg = "Too many attempts. Try again in ${lockoutSecs}s."
            } else if (SecurityUtils.verifyAppPin(context, currentPinInput)) {
                SecurityUtils.resetPinFailures(context)
                SecurityUtils.disablePin(context)
                viewModel.refreshPinEnabledState()
                showVerifyDisablePinDialog = false
                Toast.makeText(context, "PIN Security Disabled", Toast.LENGTH_SHORT).show()
            } else {
                val lockSecs = SecurityUtils.recordPinFailure(context)
                pinErrorMsg = if (lockSecs > 0L) {
                    "Too many incorrect attempts. Locked for ${lockSecs}s."
                } else {
                    "Incorrect PIN."
                }
                currentPinInput = ""
            }
        }

        AlertDialog(
            onDismissRequest = { showVerifyDisablePinDialog = false },
            title = { Text("Confirm Current PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter your current 4-digit PIN to disable App Lock.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = currentPinInput,
                        onValueChange = {
                            if (it.length <= 4 && it.all { ch -> ch.isDigit() }) {
                                currentPinInput = it
                                pinErrorMsg = null
                            }
                        },
                        label = { Text("Current 4-Digit PIN") },
                        isError = pinErrorMsg != null,
                        supportingText = pinErrorMsg?.let { msg -> { Text(msg, color = MaterialTheme.colorScheme.error) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            handleConfirmDisable()
                        }),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                        textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = handleConfirmDisable,
                    enabled = currentPinInput.length == 4
                ) {
                    Text("Disable Lock")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVerifyDisablePinDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // PIN Attempt Limit Selector Dialog
    if (showLimitSelector) {
        val options = listOf(
            3 to "3 Attempts",
            5 to "5 Attempts (Recommended)",
            10 to "10 Attempts",
            0 to "No Limit"
        )
        AlertDialog(
            onDismissRequest = { showLimitSelector = false },
            title = { Text("PIN Attempt Limit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Select how many incorrect PIN attempts are allowed before applying a temporary exponential lockout.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    options.forEach { (limitVal, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    SecurityUtils.setPinAttemptLimit(context, limitVal)
                                    pinAttemptLimit = limitVal
                                    showLimitSelector = false
                                    Toast.makeText(context, "Limit set to ${if (limitVal <= 0) "No Limit" else "$limitVal attempts"}", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, fontSize = 14.sp, fontWeight = if (pinAttemptLimit == limitVal) FontWeight.Bold else FontWeight.Normal)
                            RadioButton(
                                selected = (pinAttemptLimit == limitVal),
                                onClick = {
                                    SecurityUtils.setPinAttemptLimit(context, limitVal)
                                    pinAttemptLimit = limitVal
                                    showLimitSelector = false
                                    Toast.makeText(context, "Limit set to ${if (limitVal <= 0) "No Limit" else "$limitVal attempts"}", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLimitSelector = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Clear All Data Confirmation Dialog
    if (showClearDataConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearDataConfirmDialog = false },
            title = { Text("Permanently Clear All Data?", color = MaterialTheme.colorScheme.error) },
            text = { Text("Are you absolutely sure you want to delete ALL cash book entries, daily entries, and templates from the database? This action is completely irreversible and cannot be undone.", fontSize = 14.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDataConfirmDialog = false
                        countdownSeconds = 5
                        showDeletionCountdownDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White)
                ) {
                    Text("Delete All Data")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Countdown Dialog (Bottom-aligned modal sheet look)
    if (showDeletionCountdownDialog) {
        Dialog(
            onDismissRequest = { showDeletionCountdownDialog = false },
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f)) // Dim background
            ) {
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Title and close button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Deleting Data",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = { showDeletionCountdownDialog = false }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Cancel Deletion",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Countdown warning text (colored red)
                        Text(
                            text = "Deleting your data in $countdownSeconds seconds...",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                        )

                        // Cancel Button
                        OutlinedButton(
                            onClick = { showDeletionCountdownDialog = false },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "Cancel",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }

    // Google Sign-In Setup Warning Dialog
    if (showConfigWarningDialog) {
        AlertDialog(
            onDismissRequest = { showConfigWarningDialog = false },
            title = {
                Text(
                    text = "Google Sign-In Configuration Required",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "To enable secure Sign-In with Google, you need to configure your Google Web Client ID in the Secrets Panel in Google AI Studio.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "How to Configure:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "1. Open the Secrets panel (the key icon) in Google AI Studio.\n" +
                                       "2. Add a new secret with the name:\n" +
                                       "   GOOGLE_WEB_CLIENT_ID\n" +
                                       "3. Set its value to your Firebase/Google OAuth Web Client ID.\n" +
                                       "4. Click save and rebuild the application.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showConfigWarningDialog = false }
                ) {
                    Text("Got It")
                }
            }
        )
    }

    val backupFailedState = signOutState as? SignOutState.BackupFailed
    if (backupFailedState != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissSignOutBackupDialog() },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = if (backupFailedState.isOffline) {
                        "No Internet Connection"
                    } else {
                        "Cloud Backup Failed"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (backupFailedState.isOffline) {
                            "You have unsynced changes saved on this device. Connect to Wi-Fi or mobile data to back them up before signing out."
                        } else {
                            "Your unsynced changes are saved on this device, but couldn't be backed up to the cloud right now."
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!backupFailedState.isOffline) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(10.dp)
                        ) {
                            Text(
                                text = backupFailedState.message,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    Text(
                        text = "If you sign out now, they'll sync the next time you sign in with internet.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.retrySignOutBackup() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("retry_signout_backup_button")
                    ) {
                        Text("Retry & Sign Out", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { viewModel.signOutFromCloud(forceWithoutBackup = true) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("signout_anyway_button")
                    ) {
                        Text("Sign Out Anyway", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(
                        onClick = { viewModel.dismissSignOutBackupDialog() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_signout_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

// Global File Share Chooser helper using FileProvider
fun shareFile(context: Context, file: File, mimeType: String) {
    try {
        val authority = "${context.packageName}.fileprovider"
        val fileUri = FileProvider.getUriForFile(context, authority, file)
        
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, fileUri)
            clipData = android.content.ClipData.newRawUri("", fileUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        
        val chooser = Intent.createChooser(intent, "Share Cashbook Document").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        Log.e("ReportsToolsScreen", "Unable to share file", e)
        Toast.makeText(context, "Unable to share file.", Toast.LENGTH_LONG).show()
    }
}



