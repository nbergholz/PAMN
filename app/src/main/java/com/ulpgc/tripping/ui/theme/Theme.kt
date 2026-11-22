package com.ulpgc.tripping.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * App theme based on the "tripping" logo:
 * orange as the primary color, navy for text and steel blue as accent,
 * all over a cream background. Dynamic color is disabled so the brand
 * palette from the logo is respected on every device.
 *
 * The light primary is the darker OrangeDark, not the logo Orange, so
 * that white text on buttons and orange text on cream meet WCAG AA.
 */
private val LightColorScheme = lightColorScheme(
    primary = OrangeDark,
    onPrimary = Color.White,
    primaryContainer = OrangeContainer,
    onPrimaryContainer = OrangeDark,
    // Deep steel blue: 4.7:1 on cream, so the success message passes
    // WCAG AA (the plain SteelBlue only reached 3.1:1, point 33).
    secondary = SteelBlueDeep,
    onSecondary = Color.White,
    secondaryContainer = SteelBlueContainer,
    onSecondaryContainer = Navy,
    tertiary = Amber,
    onTertiary = Navy,
    // Own-trip bubbles in the feed (point 11): your trips get a tinted
    // bubble, everyone else's keep the neutral surfaceVariant.
    tertiaryContainer = OrangeContainer,
    onTertiaryContainer = OrangeDark,
    background = Cream,
    onBackground = Navy,
    surface = Cream,
    onSurface = Navy,
    surfaceVariant = WarmWhite,
    onSurfaceVariant = TextMuted,
    // outline draws the border of text fields, switches and outlined
    // buttons, so it must reach 3:1 (WCAG 1.4.11); dividers and other
    // decorative lines use the lighter outlineVariant.
    outline = OutlineStrong,
    outlineVariant = OutlineWarm,
    error = Maroon,
    onError = Color.White,
    // Snackbars: cream text 10.2:1 and the amber "Undo" action 5.7:1 on
    // navy (the Material defaults would make the action purple).
    inverseSurface = Navy,
    inverseOnSurface = Cream,
    inversePrimary = Amber
)

private val DarkColorScheme = darkColorScheme(
    primary = Amber,
    onPrimary = Navy,
    primaryContainer = OrangeDark,
    onPrimaryContainer = OrangeContainer,
    // Light steel blue: 6.9:1 on the navy background (the plain tone
    // was 4.4:1) and navy initials stay at 5.3:1 on top of it (point 33).
    secondary = SteelBlueLight,
    onSecondary = Navy,
    secondaryContainer = NavySurfaceVariant,
    onSecondaryContainer = CreamOnDark,
    tertiary = Amber,
    onTertiary = Navy,
    // Own-trip bubbles in the feed (point 11): the light peach would
    // wash out the muted text in the dark theme, so a warm dark tone
    // keeps it at 5.4:1.
    tertiaryContainer = OwnTripContainerDark,
    onTertiaryContainer = CreamOnDark,
    background = NavyBackground,
    onBackground = CreamOnDark,
    surface = NavyBackground,
    onSurface = CreamOnDark,
    surfaceVariant = NavySurface,
    onSurfaceVariant = Color(0xFFA9B6C2),
    outline = OutlineStrongDark,
    outlineVariant = Color(0xFF2A3D51),
    error = Color(0xFFE98B8B),
    onError = Navy,
    // Snackbars: navy text 10.2:1 and the "Undo" action 5.1:1 on cream.
    inverseSurface = Cream,
    inverseOnSurface = Navy,
    inversePrimary = OrangeDark
)

@Composable
fun PAMNTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
