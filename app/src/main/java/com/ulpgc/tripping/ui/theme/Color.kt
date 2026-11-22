package com.ulpgc.tripping.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Brand palette extracted from the official "tripping" logo:
 * burnt orange and amber over a cream background, with navy outlines
 * and steel-blue accents.
 */

// Brand colors
// Orange is too light for text (3.1:1 on cream, 3.5:1 under white text),
// so it is only used for graphics such as pins, the logo and avatars.
// Text, buttons and icons use OrangeDark, which meets WCAG AA.
val Orange = Color(0xFFDB6637)          // continents and pins in the logo
val OrangeDark = Color(0xFFA8461C)      // primary: 5.9:1 under white, 5.1:1 on cream
val OrangeContainer = Color(0xFFF9DFD0) // light orange tint (chips, indicators)
val Amber = Color(0xFFEFA741)           // paper plane
val Navy = Color(0xFF243A4F)            // wordmark and outlines: text color
val SteelBlue = Color(0xFF688DAA)       // blue pins in the logo
val SteelBlueContainer = Color(0xFFDFE8EF)
// Text tones: plain SteelBlue is 3.1:1 and plain Maroon 4.3:1 on cream,
// both under the 4.5:1 WCAG AA minimum, so the light scheme uses these
// darker tones for the success and error feedback (Phase 4, point 33).
val SteelBlueDeep = Color(0xFF456E8B)   // 4.7:1 on cream, 5.5:1 under white
val SteelBlueLight = Color(0xFF8FB3CE)  // dark theme: 6.9:1 on navy
// Darkened from the logo's 0xFFB0545B so the error text reaches AA on
// cream (4.3:1 -> 5.0:1) and stays at 5.7:1 under white (buttons). The
// pins keep the original logo red through PinPalette.
val Maroon = Color(0xFFA6484F)
val Cream = Color(0xFFF5EFDF)           // logo background
val WarmWhite = Color(0xFFFFFCF4)       // cards on top of the cream background

// Pin colors a trip can take on the map. Each one keeps at least 3:1
// against white (the ring around every pin) so the pins stay visible.
val PinPalette = listOf(
    Color(0xFFDB6637), // orange
    Color(0xFF688DAA), // steel blue
    Color(0xFFB0545B), // maroon
    Color(0xFF4E8A5B), // green
    Color(0xFF7B5EA7), // purple
    Color(0xFF2C7F86), // teal
    Color(0xFF5B6FB5), // indigo
    Color(0xFF243A4F)  // navy
)

// Own-trip bubble of the feed (point 11): a warm dark brown, dark
// enough that the muted text keeps AA on top of it (5.4:1). The light
// theme uses the peachy OrangeContainer instead.
val OwnTripContainerDark = Color(0xFF4A382C)

// Text and lines
// Darkened from 0xFF5E6C79 so the muted text also passes AA on top of
// the orange own-trip bubble (4.2:1 -> 4.8:1); on cream it goes from
// 4.7:1 to 5.3:1 (Phase 4, point 11).
val TextMuted = Color(0xFF566470)       // 5.3:1 on cream (WCAG AA)
// Light line for dividers and decorative frames only (1.3:1 on cream).
val OutlineWarm = Color(0xFFD9D1BF)
// Borders that mark a control (text fields, switches, outlined buttons,
// page dots) need 3:1 against what is around them (WCAG 1.4.11):
// 3.5:1 on cream, 4.0:1 on cards, 3.2:1 on the orange container.
val OutlineStrong = Color(0xFF867D6C)
// Dark theme counterpart: 4.5:1 on the background, 3.9:1 on cards.
val OutlineStrongDark = Color(0xFF7A8DA1)

// Dark theme surfaces (deep navy, keeps the same brand feel)
val NavyBackground = Color(0xFF1A2634)
val NavySurface = Color(0xFF213143)
val NavySurfaceVariant = Color(0xFF2A3D51)
val CreamOnDark = Color(0xFFF5EFDF)

// Legacy colors from the Android template (kept so nothing breaks)
val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)
val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)

// ---------------------------------------------------------------------------
// Alternative palette contributed by Niko (develop, 0c45c76).
// Kept so the team can pick one canonical palette later; the scheme that is
// actually applied in Theme.kt is the logo palette above, which all the
// screens and mockups were designed against. Swapping is a one-file change.
// ---------------------------------------------------------------------------
val NavyBlue = Color(0xFF2B3A4C)
val TerracottaOrange = Color(0xFFDE6C47)
val MustardYellow = Color(0xFFF0B643)
val SlateBlue = Color(0xFF6B8CA6)
val CreamBackground = Color(0xFFF7F4EB)
val WhiteSurface = Color(0xFFFFFFFF)
