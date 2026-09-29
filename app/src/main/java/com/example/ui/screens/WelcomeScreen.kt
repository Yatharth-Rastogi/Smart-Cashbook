package com.example.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.rememberRipple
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.ui.viewmodel.CscViewModel
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException

private fun getWebClientId(context: Context): String {
    val buildConfigKey = try { BuildConfig.GOOGLE_WEB_CLIENT_ID } catch (e: Throwable) { "" }
    if (buildConfigKey.isNotEmpty() && buildConfigKey != "your_web_client_id_here") {
        return buildConfigKey
    }
    
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId != 0) {
        val resKey = context.getString(resId)
        if (resKey.isNotEmpty()) {
            return resKey
        }
    }
    return ""
}

@Composable
fun WelcomeScreen(
    viewModel: CscViewModel,
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    var showConfigWarningDialog by remember { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }

    val webClientId = remember { getWebClientId(context) }
    
    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account?.idToken
            val rawDisplayName = account?.displayName ?: "Google User"
            val displayName = rawDisplayName.take(30)
            val userEmail = account?.email
            
            if (idToken != null) {
                isSigningIn = true
                viewModel.signInWithGoogle(idToken) { success, message ->
                    isSigningIn = false
                    if (success) {
                        val isReturningUser = viewModel.hasLoggedInWithGoogleBefore(userEmail)
                        viewModel.setDisplayName(displayName)
                        viewModel.setAuthChoice("google")
                        viewModel.setLoggedInWithGoogleBefore(userEmail, true)
                        
                        val greeting = if (isReturningUser) {
                            "Welcome back, $displayName!"
                        } else {
                            "Welcome, $displayName!"
                        }
                        Toast.makeText(context, greeting, Toast.LENGTH_SHORT).show()
                        
                        // Check for restore check
                        viewModel.restoreFromCloud { _, _ -> }
                        onLoginSuccess()
                    } else {
                        Toast.makeText(context, "Firebase Sign-In failed: $message", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                isSigningIn = false
                Toast.makeText(context, "Google Sign-In returned empty token.", Toast.LENGTH_SHORT).show()
            }
        } catch (e: ApiException) {
            isSigningIn = false
            Toast.makeText(context, "Sign-In cancelled or failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
    }

    // High-contrast modern premium dark layout matching screenshot
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16)) // Custom sleek obsidian black/navy base
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Section - Header Banner Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF111827) // Dark slate container
                ),
                border = BorderStroke(1.dp, Color(0xFF1E293B))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1F2937)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_premium_cashbook_logo_1789245672570),
                            contentDescription = "Smart Cashbook Logo",
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column {
                        Text(
                            text = "Smart Cashbook",
                            color = Color.White,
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
                    .padding(vertical = 40.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "Welcome!",
                    color = Color.White,
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 42.sp,
                        letterSpacing = (-1).sp
                    )
                )
                Spacer(modifier = Modifier.height(12.dp))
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
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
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
                                val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                    .requestIdToken(webClientId)
                                    .requestEmail()
                                    .build()
                                val googleSignInClient = GoogleSignIn.getClient(context, gso)
                                googleSignInClient.signOut().addOnCompleteListener {
                                    googleSignInLauncher.launch(googleSignInClient.signInIntent)
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF111827)
                        ),
                        shape = RoundedCornerShape(50.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("continue_with_google"),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_google_logo),
                            contentDescription = "Google Logo",
                            modifier = Modifier.size(24.dp),
                            tint = Color.Unspecified
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Continue with Google",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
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
                            .height(56.dp)
                            .testTag("continue_as_guest"),
                        border = BorderStroke(1.dp, Color(0xFF374151))
                    ) {
                        Text(
                            text = "Continue as Guest",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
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
