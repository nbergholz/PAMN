package com.ulpgc.tripping.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay

/**
 * Last frame shown before the language change, kept while the activity is
 * recreated in the new language. MainActivity stores it right before changing
 * the locale and [LanguageFade] consumes it, so the recreation fades in from
 * the previous screen instead of flashing a blank frame.
 *
 * It lives outside the activity on purpose: the activity instance does not
 * survive the recreation, the process does.
 */
object PendingLanguageFrame {
    var bitmap: Bitmap? by mutableStateOf(null)
}

/**
 * Draws [PendingLanguageFrame] over the whole screen and fades it out once
 * the recreated activity has painted the new language underneath. Renders
 * nothing when there is no pending frame, which is the case in every launch
 * and configuration change except the language change.
 */
@Composable
fun LanguageFade() {
    val frame = PendingLanguageFrame.bitmap ?: return
    val fade = remember { Animatable(1f) }
    LaunchedEffect(frame) {
        // Give the recreated activity a moment to paint underneath.
        delay(HOLD_MS)
        fade.animateTo(0f, tween(FADE_MS))
        PendingLanguageFrame.bitmap = null
    }
    Image(
        bitmap = frame.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            // Transient decoration: TalkBack must not stop on it.
            .clearAndSetSemantics {}
    )
}

/** Milliseconds the old frame stays opaque before the fade-out starts. */
private const val HOLD_MS = 150L

/** Milliseconds of the fade from the old frame to the new language. */
private const val FADE_MS = 300
