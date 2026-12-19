package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Immutable
data class ChatPalette(
    val chatCanvas: Color,
    val outgoingBubble: Color,
    val onOutgoingBubble: Color,
    val incomingBubble: Color,
    val onIncomingBubble: Color,
    val replyStripe: Color
)

val LocalChatPalette = staticCompositionLocalOf {
    ChatPalette(
        chatCanvas = WhatsAppDarkBg,
        outgoingBubble = EmeraldContainerDark,
        onOutgoingBubble = OnEmeraldContainerDark,
        incomingBubble = WhatsAppDarkIncomingBubble,
        onIncomingBubble = WhatsAppDarkTextPrimary,
        replyStripe = EmeraldPrimary
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmerald,
    primaryContainer = EmeraldContainerDark,
    onPrimaryContainer = OnEmeraldContainerDark,
    secondary = StatusReadBlue,
    onSecondary = Color(0xFF002433),
    secondaryContainer = Color(0xFF133645),
    onSecondaryContainer = Color(0xFFCDEEFF),
    tertiary = AmberPulse,
    background = WhatsAppDarkBg,
    onBackground = WhatsAppDarkTextPrimary,
    surface = WhatsAppDarkSurface,
    onSurface = WhatsAppDarkTextPrimary,
    surfaceContainerLow = WhatsAppDarkSurfaceContainerLow,
    surfaceContainer = WhatsAppDarkSurfaceContainer,
    surfaceContainerHigh = WhatsAppDarkSurfaceContainerHigh,
    surfaceVariant = WhatsAppDarkSurfaceVariant,
    onSurfaceVariant = WhatsAppDarkTextSecondary,
    outline = WhatsAppDarkOutline,
    outlineVariant = WhatsAppDarkOutlineVariant,
    error = ErrorCoral
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimaryDark,
    onPrimary = OnEmerald,
    primaryContainer = EmeraldContainerLight,
    onPrimaryContainer = OnEmeraldContainerLight,
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6EEFF),
    onSecondaryContainer = Color(0xFF002742),
    tertiary = AmberPulse,
    background = WhatsAppLightSurfaceVariant,
    onBackground = WhatsAppLightTextPrimary,
    surface = WhatsAppLightSurface,
    onSurface = WhatsAppLightTextPrimary,
    surfaceContainerLow = WhatsAppLightSurfaceContainerLow,
    surfaceContainer = WhatsAppLightSurfaceContainer,
    surfaceContainerHigh = WhatsAppLightSurfaceContainerHigh,
    surfaceVariant = WhatsAppLightSurfaceVariant,
    onSurfaceVariant = WhatsAppLightTextSecondary,
    outline = WhatsAppLightOutline,
    outlineVariant = WhatsAppLightOutlineVariant,
    error = ErrorCoral
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LanPulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontSize: String = "normal",
    isBoldFont: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val chatPalette = if (darkTheme) {
        ChatPalette(
            chatCanvas = WhatsAppDarkBg,
            outgoingBubble = EmeraldContainerDark,
            onOutgoingBubble = OnEmeraldContainerDark,
            incomingBubble = WhatsAppDarkIncomingBubble,
            onIncomingBubble = WhatsAppDarkTextPrimary,
            replyStripe = EmeraldPrimary
        )
    } else {
        ChatPalette(
            chatCanvas = WhatsAppLightBg,
            outgoingBubble = EmeraldContainerLight,
            onOutgoingBubble = OnEmeraldContainerLight,
            incomingBubble = WhatsAppLightSurface,
            onIncomingBubble = WhatsAppLightTextPrimary,
            replyStripe = EmeraldPrimaryDark
        )
    }

    CompositionLocalProvider(
        LocalChatPalette provides chatPalette,
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildAppTypography(fontSize = fontSize, isBoldFont = isBoldFont),
            shapes = AppShapes,
            content = content
        )
    }
}
