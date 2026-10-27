package com.example.pamn.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color

// Light Theme Palette
private val LightColorScheme = lightColorScheme(
    primary = NavyBlue,
    secondary = TerracottaOrange,
    tertiary = MustardYellow,
    background = CreamBackground,
    surface = WhiteSurface,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = NavyBlue,
    onSurface = NavyBlue
)

// Dark Theme Palette (Adjusted for contrast)
private val DarkColorScheme = darkColorScheme(
    primary = TerracottaOrange, 
    secondary = MustardYellow,
    tertiary = SlateBlue,
    background = NavyBlue, // Uses the dark blue as background in dark mode
    surface = Color(0xFF1E293B), // Slightly lighter blue for surfaces
    onPrimary = NavyBlue,
    onSecondary = NavyBlue,
    onBackground = CreamBackground,
    onSurface = CreamBackground
)

@Composable
fun PAMNTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}