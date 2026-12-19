package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PeerAvatar(
    name: String,
    avatarColor: Int,
    isOnline: Boolean,
    isGroup: Boolean = false,
    groupIconKey: String = "HUB",
    avatarIconKey: String = "DEFAULT",
    size: Dp = 50.dp,
    showStatusDot: Boolean = true
) {
    val baseColor = Color(avatarColor)
    val gradient = Brush.linearGradient(
        colors = listOf(baseColor, baseColor.copy(alpha = 0.72f))
    )

    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(gradient)
                .border(
                    width = 1.5.dp,
                    color = if (isOnline) StatusOnlineGreen.copy(alpha = 0.55f)
                    else Color.White.copy(alpha = 0.14f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isGroup) {
                Icon(
                    imageVector = groupIconForKey(groupIconKey),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.52f)
                )
            } else if (avatarIconKey != "DEFAULT") {
                Icon(
                    imageVector = avatarIconForKey(avatarIconKey),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.54f)
                )
            } else {
                val initials = extractInitials(name)
                Text(
                    text = initials,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.36f).sp
                )
            }
        }

        if (showStatusDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.28f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(if (isOnline) StatusOnlineGreen else StatusOfflineSlate)
            )
        }
    }
}

fun avatarIconForKey(key: String): ImageVector {
    return when (key) {
        "PERSON" -> Icons.Rounded.Person
        "FACE" -> Icons.Rounded.Face
        "ROCKET" -> Icons.Rounded.RocketLaunch
        "BOLT" -> Icons.Rounded.Bolt
        "STAR" -> Icons.Rounded.Star
        else -> Icons.Rounded.Person
    }
}

fun groupIconForKey(key: String): ImageVector {
    return when (key) {
        "HUB" -> Icons.Rounded.Hub
        "WORK" -> Icons.Rounded.Work
        "STUDY" -> Icons.Rounded.School
        "FAMILY" -> Icons.Rounded.Home
        "GAME" -> Icons.Rounded.SportsEsports
        "TRAVEL" -> Icons.Rounded.Flight
        else -> Icons.Rounded.Groups
    }
}

@Composable
fun RadarPulseDot(isActive: Boolean, modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "radar_pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    Box(
        modifier = modifier.size(16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .scale(scale)
                    .clip(CircleShape)
                    .background(StatusOnlineGreen.copy(alpha = alpha))
            )
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isActive) StatusOnlineGreen else StatusOfflineSlate)
        )
    }
}

fun extractInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts[0].first()}${parts[1].first()}".uppercase()
    }
}

fun formatTimeShort(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return ""
    val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    return fmt.format(Date(timestampMillis))
}

fun formatRelativeTimeArabic(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return ""
    val diffSec = ((System.currentTimeMillis() - timestampMillis) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "الآن"
        diffSec < 3600L -> "منذ ${diffSec / 60L} د"
        else -> "منذ ${diffSec / 3600L} س"
    }
}

fun formatFileSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
