package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme =
  darkColorScheme(
    primary = Color(0xFF3B82F6), // Vibrant Blue
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1B2D4E), // Solid premium deep navy container (opaque)
    onPrimaryContainer = Color(0xFF93C5FD), // Light blue text
    secondary = Color(0xFF10B981), // Premium emerald green accent
    onSecondary = Color.White,
    background = Color(0xFF090D16), // Ultra premium deep space black
    onBackground = Color(0xFFF3F4F6), // Off-white
    surface = Color(0xFF121826), // Polished dark panels
    onSurface = Color(0xFFF3F4F6), // Off-white text
    surfaceVariant = Color(0xFF1B2336), // Slightly elevated panel for inputs/cards
    onSurfaceVariant = Color(0xFF9CA3AF), // Muted text/label slate
    outline = Color(0xFF24304A), // Subtle premium borders
    outlineVariant = Color(0xFF1E283E), // Subtly elevated outline
    error = Color(0xFFEE0E0B), // Vibrant Image Red Color (HEX #EE0E0B)
    errorContainer = Color(0xFF3F0A0A), // Deep dark premium velvet red container (luxury burgundy shadow)
    onError = Color.White,
    onErrorContainer = Color(0xFFFCA5A5) // Soft bright rose pink text
  )

private val LightColorScheme =
  lightColorScheme(
    primary = Color(0xFF2563EB), // Vibrant Blue
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEFF6FF), // Blue 50
    onPrimaryContainer = Color(0xFF1E40AF), // Blue 800
    secondary = Color(0xFF10B981), // Emerald accent
    onSecondary = Color.White,
    background = Color(0xFFF8FAFC), // Premium light background (Slate 50)
    onBackground = Color(0xFF111827), // Slate 900
    surface = Color(0xFFFFFFFF), // Pure white cards/panels
    onSurface = Color(0xFF111827), // Slate 900
    surfaceVariant = Color(0xFFF1F5F9), // Slate 100
    onSurfaceVariant = Color(0xFF4B5563), // Slate 600
    outline = Color(0xFFE2E8F0), // Slate 200
    outlineVariant = Color(0xFFF1F5F9), // Slate 100
    error = Color(0xFFB32624), // Premium Red Color (HEX #B32624)
    errorContainer = Color(0xFFFCE8E6), // Soft elegant premium Rose/Red background container
    onError = Color.White,
    onErrorContainer = Color(0xFF7F1D1D) // Deep crimson text
  )

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  // Disabling dynamic colors by default to ensure our custom premium SaaS theme is consistently used
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }

      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
