package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.HybridCyan
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

object SanadMotionSpecs {
    const val NAV_TRANSITION_MS = 210
    const val TAB_FADE_MS = 160
    const val STAGGER_STEP_MS = 28L
    const val MAX_STAGGER_INDEX = 6

    val gentleSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = Spring.StiffnessMediumLow
    )

    val snappySpring = spring<Float>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMedium
    )
}

/**
 * Crisp, calm staggered reveal for cards and list sections that completes quickly
 * without stalling scroll or interaction.
 */
@Composable
fun SanadStaggeredReveal(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val alpha = remember { Animatable(0f) }
    val translateY = remember { Animatable(14f) }

    LaunchedEffect(Unit) {
        val cappedIndex = index.coerceIn(0, SanadMotionSpecs.MAX_STAGGER_INDEX)
        val delayMs = cappedIndex * SanadMotionSpecs.STAGGER_STEP_MS
        if (delayMs > 0L) delay(delayMs)
        launch {
            alpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
            )
        }
        launch {
            translateY.animateTo(
                targetValue = 0f,
                animationSpec = SanadMotionSpecs.gentleSpring
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha.value
            this.translationY = translateY.value
        }
    ) {
        content()
    }
}

/**
 * Calm, responsive harmonic waveform visualizer accompanying local and imported
 * ringtone previews without flashing or visual noise.
 */
@Composable
fun RingtoneWaveformVisualizer(
    isPlaying: Boolean,
    pitchHz: Int,
    tempoBpm: Int,
    isImportedMode: Boolean,
    modifier: Modifier = Modifier
) {
    val barCount = 24
    val cycleMs = remember(tempoBpm) {
        ((60_000f / tempoBpm.coerceIn(70, 180)) * 2f).toInt().coerceIn(700, 1650)
    }
    val pitchNormalized = remember(pitchHz) {
        ((pitchHz.coerceIn(330, 1100) - 330f) / (1100f - 330f)).coerceIn(0f, 1f)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "ringtone_waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveform_phase"
    )
    val energy by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.16f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "waveform_energy"
    )
    val activeAccent by animateColorAsState(
        targetValue = when {
            isPlaying && isImportedMode -> HybridCyan
            isPlaying -> EmeraldPrimary
            else -> MaterialTheme.colorScheme.outline
        },
        animationSpec = tween(durationMillis = 220),
        label = "waveform_accent"
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isPlaying) activeAccent.copy(alpha = 0.42f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val step = w / barCount
            val barWidth = (step * 0.52f).coerceIn(2.5.dp.toPx(), 6.dp.toPx())
            val centerY = h / 2f
            val freqFactor = 1.3f + pitchNormalized * 1.6f
            val barBrush = Brush.verticalGradient(
                colors = listOf(
                    activeAccent,
                    EmeraldPrimary.copy(alpha = if (isPlaying) 0.72f else 0.35f)
                )
            )

            for (i in 0 until barCount) {
                val normIdx = i.toFloat() / (barCount - 1)
                val bellEnvelope = sin(normIdx * PI).toFloat().coerceAtLeast(0.18f)
                val dynamicWave = if (isPlaying) {
                    val v = sin(phase + i * 0.55f * freqFactor) * 0.5f +
                        sin(phase * 1.5f - i * 0.35f) * 0.5f
                    (0.32f + 0.68f * abs(v))
                } else {
                    0.34f + 0.36f * abs(sin(i * 0.65f))
                }
                val barHeight = (h * bellEnvelope * dynamicWave * energy)
                    .coerceIn(3.dp.toPx(), h)
                val x = i * step + (step - barWidth) / 2f
                val top = centerY - barHeight / 2f

                drawRoundRect(
                    brush = barBrush,
                    topLeft = Offset(x, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}

/**
 * Dignified, calm connectivity indicator reflecting LAN/Hybrid readiness and
 * link health without ever revealing local IP addresses on public screens.
 */
@Composable
fun HybridConnectivityPulseBadge(
    isLanConnected: Boolean,
    isInternetAvailable: Boolean,
    hybridEnabled: Boolean,
    hybridReachable: Boolean,
    statusText: String,
    modifier: Modifier = Modifier
) {
    val dotColor by animateColorAsState(
        targetValue = when {
            isLanConnected && hybridReachable -> StatusOnlineGreen
            isLanConnected -> StatusOnlineGreen
            hybridEnabled && isInternetAvailable -> HybridCyan
            else -> StatusOfflineSlate
        },
        animationSpec = tween(durationMillis = 250),
        label = "connectivity_dot_color"
    )

    Surface(
        shape = RoundedCornerShape(50),
        color = dotColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.32f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = dotColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
