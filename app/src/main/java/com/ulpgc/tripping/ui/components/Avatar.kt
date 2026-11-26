package com.ulpgc.tripping.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.Amber
import com.ulpgc.tripping.ui.theme.Maroon
import com.ulpgc.tripping.ui.theme.Navy
import com.ulpgc.tripping.ui.theme.PAMNTheme
import com.ulpgc.tripping.ui.theme.SteelBlueDeep

/**
 * Background / initial pairs. Each combination keeps the letter at
 * 4.5:1 or better (WCAG AA): white on the three dark tints, navy on
 * amber, the only light one. The orange and the blue are darkened
 * versions of the logo colors — with white initials the plain ones
 * only reached 3.5:1 and 2.0:1 (Phase 4, point 33).
 */
private val avatarColors = listOf(
    Color(0xFFBE5020) to Color.White,
    SteelBlueDeep to Color.White,
    Amber to Navy,
    Maroon to Color.White
)

/**
 * Circle avatar: the profile photo when [photoUrl] is set, otherwise the
 * first letter of the username, tinted with a deterministic color from
 * the brand palette. The letter also shows while the photo loads or when
 * it cannot be loaded.
 */
@Composable
fun Avatar(
    username: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    photoUrl: String? = null
) {
    val (background, initialColor) =
        avatarColors[(username.sumOf { it.code } % avatarColors.size)]
    val fontScale = LocalDensity.current.fontScale
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = username.take(1).uppercase(),
            color = initialColor,
            fontWeight = FontWeight.Bold,
            // The circle is a fixed size, so the letter must not grow
            // with the system font scale: dividing the sp by the scale
            // keeps it fitting inside at 200% too (Phase 3, point 46).
            fontSize = ((size.value / 2.3f) / fontScale).sp,
            maxLines = 1,
            // Decorative like the photo: the username is always shown
            // next to the avatar, so TalkBack should not read a bare "T"
            // (also not while a photo covers the letter).
            modifier = Modifier.clearAndSetSemantics {}
        )
        if (photoUrl != null) {
            AsyncImage(
                model = photoUrl,
                // Decorative: the username is always shown next to it.
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Full-screen view of a profile photo on a dark backdrop. A tap anywhere,
 * the close button or the back gesture dismisses it.
 */
@Composable
fun ProfilePhotoDialog(
    photoUrl: String,
    username: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.9f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(R.string.action_close),
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = photoUrl,
                contentDescription = stringResource(R.string.cd_profile_photo_of, username),
                // The whole photo, not the circle crop of the avatar.
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = Color.White
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun AvatarPreview() {
    PAMNTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(username = "Daniela", size = 56.dp)
            Avatar(username = "Nicolas", size = 56.dp, photoUrl = "https://example.com/avatar.jpg")
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF202020)
@Composable
private fun ProfilePhotoDialogPreview() {
    PAMNTheme {
        ProfilePhotoDialog(
            photoUrl = "https://example.com/profile.jpg",
            username = "Daniela",
            onDismiss = {}
        )
    }
}
