package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldPrimaryDark
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AuthGateBackdrop(
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        val baseBrush = if (isDarkTheme) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF091318),
                    Color(0xFF0E1F27),
                    Color(0xFF09141A)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFE7F4EE),
                    Color(0xFFF6FBF8),
                    Color(0xFFE9F3EE)
                )
            )
        }
        drawRect(brush = baseBrush)

        // Soft ambient top-start glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    if (isDarkTheme) EmeraldPrimary.copy(alpha = 0.16f) else EmeraldPrimary.copy(alpha = 0.13f),
                    Color.Transparent
                ),
                center = Offset(w * 0.18f, h * 0.14f),
                radius = maxOf(w, h) * 0.55f
            ),
            radius = maxOf(w, h) * 0.55f,
            center = Offset(w * 0.18f, h * 0.14f)
        )

        // Soft ambient bottom-end glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    if (isDarkTheme) Color(0xFF0F766E).copy(alpha = 0.14f) else Color(0xFF34D399).copy(alpha = 0.12f),
                    Color.Transparent
                ),
                center = Offset(w * 0.86f, h * 0.85f),
                radius = maxOf(w, h) * 0.52f
            ),
            radius = maxOf(w, h) * 0.52f,
            center = Offset(w * 0.86f, h * 0.85f)
        )

        // Subtle organic horizon waves for visual unity across onboarding and lock screens
        val waveColor = if (isDarkTheme) {
            Color(0xFF5EEAD4).copy(alpha = 0.045f)
        } else {
            Color(0xFF0D9488).copy(alpha = 0.055f)
        }
        val strokeWidth = 1.25.dp.toPx()
        val waveBands = listOf(0.24f, 0.58f, 0.84f)
        waveBands.forEachIndexed { idx, band ->
            val path = Path()
            val baseY = h * band
            val amp = (14 + idx * 5).dp.toPx()
            var x = 0f
            path.moveTo(0f, baseY)
            while (x <= w) {
                val yOff = sin((x / maxOf(w, 1f)) * 2.5f * PI.toFloat() + idx) * amp
                path.lineTo(x, baseY + yOff)
                x += 18.dp.toPx()
            }
            drawPath(
                path = path,
                color = waveColor,
                style = Stroke(width = strokeWidth)
            )
        }
    }
}

@Composable
fun AuthGateResponsiveScaffold(
    isDarkTheme: Boolean,
    stepBadge: String?,
    subtitleTitle: String,
    subtitleBody: String,
    emblemIcon: ImageVector,
    testTag: String,
    modifier: Modifier = Modifier,
    footerNotice: String = "تعمل بياناتك وإعداداتك محلياً بالكامل ولا تغادر شبكتك.",
    cardContent: @Composable ColumnScope.(isCompactHeight: Boolean) -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(testTag)
    ) {
        AuthGateBackdrop(isDarkTheme = isDarkTheme)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center
        ) {
            val isCompactHeight = maxHeight < 660.dp
            val emblemOuterSize = if (isCompactHeight) 74.dp else 88.dp
            val emblemInnerSize = if (isCompactHeight) 62.dp else 74.dp
            val iconSize = if (isCompactHeight) 30.dp else 36.dp
            val verticalPad = if (isCompactHeight) 14.dp else 24.dp

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = verticalPad),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!stepBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = EmeraldPrimary.copy(alpha = if (isDarkTheme) 0.16f else 0.12f),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.28f))
                    ) {
                        Text(
                            text = stepBadge,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDarkTheme) Color(0xFF6EE7B7) else Color(0xFF047857),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 14.dp))
                }

                // Harmonious layered emblem with outer halo ring
                Box(
                    modifier = Modifier
                        .size(emblemOuterSize)
                        .clip(CircleShape)
                        .background(EmeraldPrimary.copy(alpha = if (isDarkTheme) 0.14f else 0.10f))
                        .border(
                            width = 1.dp,
                            color = EmeraldPrimary.copy(alpha = 0.25f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(emblemInnerSize)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(EmeraldPrimary, EmeraldPrimaryDark)
                                )
                            )
                            .border(
                                width = 1.5.dp,
                                color = Color.White.copy(alpha = 0.28f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = emblemIcon,
                            contentDescription = stringResource(R.string.app_name),
                            tint = Color.White,
                            modifier = Modifier.size(iconSize)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 10.dp else 14.dp))

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = subtitleTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDarkTheme) Color(0xFF34D399) else Color(0xFF008069),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = subtitleBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )

                Spacer(modifier = Modifier.height(if (isCompactHeight) 14.dp else 20.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(
                            alpha = if (isDarkTheme) 0.92f else 0.97f
                        )
                    ),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = if (isDarkTheme) 0.22f else 0.14f)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = 18.dp,
                                vertical = if (isCompactHeight) 16.dp else 20.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 10.dp else 14.dp)
                    ) {
                        cardContent(isCompactHeight)
                    }
                }

                Spacer(modifier = Modifier.height(if (isCompactHeight) 12.dp else 16.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(
                        alpha = if (isDarkTheme) 0.72f else 0.85f
                    ),
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = footerNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
