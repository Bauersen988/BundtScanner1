package com.example.myapplication.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Teal palette matching the user's Google Sheet header (#0B6E5C)
val SheetTeal = Color(0xFF0B6E5C)
val SheetTealDark = Color(0xFF074F42)
val SheetTealContainer = Color(0xFFCFF2E9)
val SheetTealOnContainer = Color(0xFF042B23)
val WarmAmber = Color(0xFFB76E00)
val WarmAmberContainer = Color(0xFFFFEBC8)

private val LightColors = lightColorScheme(
    primary = SheetTeal,
    onPrimary = Color.White,
    primaryContainer = SheetTealContainer,
    onPrimaryContainer = SheetTealOnContainer,
    secondary = Color(0xFF3E6359),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EAE4),
    onSecondaryContainer = Color(0xFF102A23),
    tertiary = WarmAmber,
    tertiaryContainer = WarmAmberContainer,
    surface = Color(0xFFF7FAF9),
    surfaceVariant = Color(0xFFE7F0ED),
    background = Color(0xFFF7FAF9)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5AD4BA),
    onPrimary = Color(0xFF00382E),
    primaryContainer = SheetTealDark,
    onPrimaryContainer = SheetTealContainer,
    secondary = Color(0xFFA7CCC1),
    onSecondary = Color(0xFF11352C),
    secondaryContainer = Color(0xFF284B42),
    onSecondaryContainer = Color(0xFFCDE9E0),
    surface = Color(0xFF101614),
    surfaceVariant = Color(0xFF1E2A27),
    background = Color(0xFF101614)
)

@Composable
fun BundtScannerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
