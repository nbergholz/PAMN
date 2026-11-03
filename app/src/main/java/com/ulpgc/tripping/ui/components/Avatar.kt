package com.ulpgc.tripping.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ulpgc.tripping.ui.theme.Amber
import com.ulpgc.tripping.ui.theme.Maroon
import com.ulpgc.tripping.ui.theme.Orange
import com.ulpgc.tripping.ui.theme.SteelBlue

private val avatarColors = listOf(Orange, SteelBlue, Amber, Maroon)

/**
 * Circle avatar with the first letter of the username, tinted with a
 * deterministic color from the brand palette.
 */
@Composable
fun Avatar(
    username: String,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val background = avatarColors[(username.sumOf { it.code } % avatarColors.size)]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = username.take(1).uppercase(),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value / 2.3f).sp,
            style = MaterialTheme.typography.titleMedium
        )
    }
}
