package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.*
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.CscViewModel
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.example.utils.SecurityUtils

enum class AppTab {
    CASH_BOOK, TEMPLATES, CUSTOMERS, ANALYTICS, REPORTS_TOOLS
}

class MainActivity : ComponentActivity() {
    private val viewModel: CscViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val appTheme by viewModel.appTheme.collectAsState()
            val darkTheme = when (appTheme) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            MyApplicationTheme(darkTheme = darkTheme) {
                val context = LocalContext.current
                val isPinEnabled by viewModel.isPinEnabled.collectAsState()
                val activeScopeKey by viewModel.activeScopeKey.collectAsState()
                var isUnlocked by remember { mutableStateOf(!SecurityUtils.isPinEnabled(context)) }

                val protectScreen = isPinEnabled || !isUnlocked
                DisposableEffect(protectScreen) {
                    if (protectScreen) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    onDispose { }
                }

                // Automatically re-lock the application when it goes to the background (ON_STOP)
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_STOP) {
                            if (SecurityUtils.isPinEnabled(context)) {
                                isUnlocked = false
                            }
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                var showSplash by remember { mutableStateOf(true) }

                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(800) // Fast and snappy 0.8 seconds premium splash screen
                    showSplash = false
                }

                if (showSplash) {
                    SplashScreenView()
                } else {
                    val authChoice by viewModel.authChoice.collectAsState()

                    if (authChoice == "none") {
                        WelcomeScreen(
                            viewModel = viewModel,
                            onLoginSuccess = {
                                isUnlocked = !SecurityUtils.isPinEnabled(context)
                            }
                        )
                    } else if (!isUnlocked) {
                        PinLockScreen(onVerified = { isUnlocked = true })
                    } else {
                        key(activeScopeKey) {
                            MainAppScaffold(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScaffold(viewModel: CscViewModel) {
    var currentTab by remember { mutableStateOf(AppTab.CASH_BOOK) }
    BackHandler(enabled = currentTab != AppTab.CASH_BOOK) {
        currentTab = AppTab.CASH_BOOK
    }
    val userName by viewModel.userDisplayName.collectAsState()
    val avatarLetter = remember(userName) {
        if (userName.equals("Admin", ignoreCase = true)) {
            "A"
        } else {
            userName.trim().firstOrNull()?.toString()?.uppercase() ?: "A"
        }
    }

    Scaffold(
        topBar = {
            val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
            val timeOfDay = remember {
                val cal = java.util.Calendar.getInstance()
                when (cal.get(java.util.Calendar.HOUR_OF_DAY)) {
                    in 0..11 -> "Good Morning"
                    in 12..16 -> "Good Afternoon"
                    else -> "Good Evening"
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(WindowInsets.statusBars),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    // Profile Initials Avatar with deep premium gradient
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                    colors = listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = avatarLetter,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "$timeOfDay,",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = userName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        bottomBar = {
            val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF0F1420) else Color(0xFFF1F5F9)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0)
                    )
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CustomNavigationItem(
                        selected = currentTab == AppTab.CASH_BOOK,
                        onClick = { currentTab = AppTab.CASH_BOOK },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Home", modifier = Modifier.size(20.dp)) },
                        label = "Home"
                    )
                    CustomNavigationItem(
                        selected = currentTab == AppTab.TEMPLATES,
                        onClick = { currentTab = AppTab.TEMPLATES },
                        icon = { Icon(Icons.Default.List, contentDescription = "Templates", modifier = Modifier.size(20.dp)) },
                        label = "Templates"
                    )
                    CustomNavigationItem(
                        selected = currentTab == AppTab.CUSTOMERS,
                        onClick = { currentTab = AppTab.CUSTOMERS },
                        icon = { Icon(Icons.Default.Person, contentDescription = "Customer", modifier = Modifier.size(20.dp)) },
                        label = "Customer"
                    )
                    CustomNavigationItem(
                        selected = currentTab == AppTab.ANALYTICS,
                        onClick = { currentTab = AppTab.ANALYTICS },
                        icon = { Icon(Icons.Default.DateRange, contentDescription = "Reports", modifier = Modifier.size(20.dp)) },
                        label = "Reports"
                    )
                    CustomNavigationItem(
                        selected = currentTab == AppTab.REPORTS_TOOLS,
                        onClick = { currentTab = AppTab.REPORTS_TOOLS },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(20.dp)) },
                        label = "Settings"
                    )
                }
            }
        }
    }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
            ) {
                when (currentTab) {
                AppTab.CASH_BOOK -> CashBookScreen(viewModel = viewModel)
                AppTab.TEMPLATES -> TemplatesScreen(viewModel = viewModel)
                AppTab.CUSTOMERS -> CustomersScreen(viewModel = viewModel)
                AppTab.ANALYTICS -> AnalyticsScreen(viewModel = viewModel)
                AppTab.REPORTS_TOOLS -> ReportsToolsScreen(viewModel = viewModel)
            }
        }
    }
}
}

@Composable
fun RowScope.CustomNavigationItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    label: String
) {
    val duration = 250
    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
    
    // Premium, custom designed active and inactive colors
    val activeContentColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
    val inactiveContentColor = if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8)
 
    val contentColor by animateColorAsState(
        targetValue = if (selected) activeContentColor else inactiveContentColor,
        animationSpec = tween(durationMillis = duration),
        label = "nav_color"
    )
  
    val glowColor = if (isDark) {
        Color(0xFF38BDF8).copy(alpha = 0.08f)
    } else {
        Color(0xFF2563EB).copy(alpha = 0.05f)
    }

    Box(
        modifier = Modifier
            .weight(1f)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .drawBehind {
                if (selected) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor,
                                glowColor.copy(alpha = 0.02f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = size.minDimension * 0.5f
                        ),
                        radius = size.minDimension * 0.5f
                    )
                }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 2.dp)
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                icon()
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    letterSpacing = (-0.25).sp
                )
            }
        }
    }
}
