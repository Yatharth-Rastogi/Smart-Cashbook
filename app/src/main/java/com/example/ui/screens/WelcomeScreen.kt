package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.viewmodel.CscViewModel
import com.example.utils.AuthHelper

@Composable
fun WelcomeScreen(
    viewModel: CscViewModel,
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showConfigWarningDialog by remember { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }

    val webClientId = remember { AuthHelper.resolveWebClientId(context) }
    
    val appContext = context.applicationContext
    val completeGoogleSignIn: (String, String, String?) -> Unit = { idToken, displayName, userEmail ->
        viewModel.completeGoogleSignIn(idToken, displayName, userEmail) { success, message, isReturningUser, _ ->
            isSigningIn = false
            if (success) {
                val greeting = if (isReturningUser) {
                    "Welcome back, $displayName!"
                } else {
                    "Welcome, $displayName!"
                }
                Toast.makeText(appContext, greeting, Toast.LENGTH_SHORT).show()
                onLoginSuccess()
            } else {
                Toast.makeText(appContext, "Firebase Sign-In failed: $message", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(webClientId) {
        if (webClientId.isNotEmpty()) {
            AuthHelper.attemptSilentAutoSignIn(
                context = context,
                scope = coroutineScope,
                onSignInWithToken = { idToken, displayName, userEmail ->
                    isSigningIn = true
                    completeGoogleSignIn(idToken, displayName, userEmail)
                },
                onUnavailable = { }
            )
        }
    }

    // High-contrast modern premium dark layout matching screenshot
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16)) // Custom sleek obsidian black/navy base
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter
    ) {
        val minHeight = maxHeight
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Section - Header Banner Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF111827) // Dark slate container
                ),
                border = BorderStroke(1.dp, Color(0xFF1E293B))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF090D16))
                            .border(
                                BorderStroke(1.dp, Color(0xFF1E293B)),
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_brand_mark),
                            contentDescription = "Smart CashBook Logo",
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Smart Cashbook",
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            )
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Cloud Powered: Seamless Sync, Instant Restores!",
                            color = Color(0xFF9CA3AF),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Medium
                            )
                        )
                    }
                }
            }

            // Middle Section - Dynamic typography greeting & description
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 28.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "Welcome!",
                    color = Color.White,
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 38.sp,
                        letterSpacing = (-1).sp
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Organize your financial life with ease.",
                    color = Color(0xFF9CA3AF),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Normal,
                        lineHeight = 24.sp
                    )
                )
            }

            // Bottom Section - Beautiful tactile action buttons
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isSigningIn) {
                    CircularProgressIndicator(color = Color.White)
                } else {
                    // Continue with Google Button
                    Button(
                        onClick = {
                            if (webClientId.isEmpty()) {
                                showConfigWarningDialog = true
                            } else {
                                isSigningIn = true
                                AuthHelper.signInWithGoogle(
                                    context = context,
                                    scope = coroutineScope,
                                    onSignInWithToken = { idToken, displayName, userEmail ->
                                        completeGoogleSignIn(idToken, displayName, userEmail)
                                    },
                                    onCancelled = {
                                        isSigningIn = false
                                        Toast.makeText(context, "Sign-In cancelled", Toast.LENGTH_SHORT).show()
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF111827)
                        ),
                        shape = RoundedCornerShape(50.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 54.dp)
                            .testTag("continue_with_google"),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_google_logo),
                            contentDescription = "Google Logo",
                            modifier = Modifier.size(22.dp),
                            tint = Color.Unspecified
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Continue with Google",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Continue as Guest Button
                    Button(
                        onClick = {
                            viewModel.setDisplayName("Admin")
                            viewModel.setAuthChoice("guest")
                            Toast.makeText(context, "Welcome back, Admin!", Toast.LENGTH_SHORT).show()
                            onLoginSuccess()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1F2937),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(50.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 54.dp)
                            .testTag("continue_as_guest"),
                        border = BorderStroke(1.dp, Color(0xFF374151))
                    ) {
                        Text(
                            text = "Continue as Guest",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    if (showConfigWarningDialog) {
        AlertDialog(
            onDismissRequest = { showConfigWarningDialog = false },
            title = { Text("Google Sign-In Unconfigured") },
            text = {
                Text(
                    "Google Web Client ID is not configured. Please supply a valid Web Client ID in the Secrets panel under GOOGLE_WEB_CLIENT_ID to enable cloud backups.\n\n" +
                    "For now, please use the \"Continue as Guest\" option."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfigWarningDialog = false
                        viewModel.setDisplayName("Admin")
                        viewModel.setAuthChoice("guest")
                        Toast.makeText(context, "Continuing as Guest", Toast.LENGTH_SHORT).show()
                        onLoginSuccess()
                    }
                ) {
                    Text("Continue as Guest")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfigWarningDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
