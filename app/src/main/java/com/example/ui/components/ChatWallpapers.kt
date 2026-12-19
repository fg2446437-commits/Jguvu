package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.LanAppContainer
import com.example.ui.theme.LocalChatPalette
import com.example.ui.theme.WhatsAppDarkBg
import com.example.ui.theme.WhatsAppLightBg
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

object ChatWallpaperIds {
    const val DOODLE_CLASSIC = "doodle_classic"
    const val EMERALD_MESH = "emerald_mesh"
    const val MIDNIGHT_STARS = "midnight_stars"
    const val WARM_SAND = "warm_sand"
    const val OCEAN_GRID = "ocean_grid"
    const val BOTANICAL_WAVES = "botanical_waves"
    const val SOLID_MINIMAL = "solid_minimal"
    const val CUSTOM_IMAGE = "custom_image"
}

data class ChatWallpaperPreset(
    val id: String,
    val title: String
)

val ChatWallpaperPresets = listOf(
    ChatWallpaperPreset(ChatWallpaperIds.DOODLE_CLASSIC, "نقوش سند الكلاسيكية"),
    ChatWallpaperPreset(ChatWallpaperIds.EMERALD_MESH, "زمردي هادئ"),
    ChatWallpaperPreset(ChatWallpaperIds.MIDNIGHT_STARS, "أفق النجوم"),
    ChatWallpaperPreset(ChatWallpaperIds.WARM_SAND, "رملي دافئ"),
    ChatWallpaperPreset(ChatWallpaperIds.OCEAN_GRID, "شبكة محيطية"),
    ChatWallpaperPreset(ChatWallpaperIds.BOTANICAL_WAVES, "موجات ناعمة"),
    ChatWallpaperPreset(ChatWallpaperIds.SOLID_MINIMAL, "لون موحد")
)

fun wallpaperTitleForId(id: String): String {
    if (id == ChatWallpaperIds.CUSTOM_IMAGE) return "صورة مخصصة من الجهاز"
    return ChatWallpaperPresets.firstOrNull { it.id == id }?.title ?: "نقوش سند الكلاسيكية"
}

@Composable
fun ChatWallpaperBackground(
    wallpaperId: String,
    customImagePath: String?,
    darkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val chatPalette = LocalChatPalette.current
    val customFile = customImagePath?.let { File(it) }?.takeIf { it.exists() && it.isFile }

    if (wallpaperId == ChatWallpaperIds.CUSTOM_IMAGE && customFile != null) {
        Box(modifier = modifier) {
            AsyncImage(
                model = customFile,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle contrast scrim so chat bubbles & timestamps remain clearly legible
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (darkTheme) Color.Black.copy(alpha = 0.36f)
                        else Color.White.copy(alpha = 0.22f)
                    )
            )
        }
        return
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        when (wallpaperId) {
            ChatWallpaperIds.EMERALD_MESH -> {
                val brush = if (darkTheme) {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF071A17), Color(0xFF0C2420), Color(0xFF08141A)),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFFE5F4EC), Color(0xFFEDF7F1), Color(0xFFDDF0E6)),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                }
                drawRect(brush = brush)
                val lineColor = if (darkTheme) Color(0xFF00A884).copy(alpha = 0.035f)
                else Color(0xFF008069).copy(alpha = 0.03f)
                val step = 54.dp.toPx()
                val stroke = 1.dp.toPx()
                var x = -h
                while (x < w + h) {
                    drawLine(
                        color = lineColor,
                        start = Offset(x, 0f),
                        end = Offset(x + h, h),
                        strokeWidth = stroke
                    )
                    drawLine(
                        color = lineColor,
                        start = Offset(x + h, 0f),
                        end = Offset(x, h),
                        strokeWidth = stroke
                    )
                    x += step
                }
            }

            ChatWallpaperIds.MIDNIGHT_STARS -> {
                val brush = if (darkTheme) {
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0A101F), Color(0xFF0E1B2D), Color(0xFF0A141E))
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFFE7EFFA), Color(0xFFF0F4FA), Color(0xFFE2ECF7))
                    )
                }
                drawRect(brush = brush)
                val dotColor = if (darkTheme) Color(0xFF93C5FD).copy(alpha = 0.14f)
                else Color(0xFF3B82F6).copy(alpha = 0.09f)
                val accentDot = if (darkTheme) Color(0xFF53BDEB).copy(alpha = 0.16f)
                else Color(0xFF0284C7).copy(alpha = 0.11f)
                val step = 42.dp.toPx()
                var row = 0
                var y = step * 0.4f
                while (y < h) {
                    var col = 0
                    var x = if (row % 2 == 0) step * 0.35f else step * 0.8f
                    while (x < w) {
                        val isStar = (row * 7 + col * 11) % 5 == 0
                        drawCircle(
                            color = if (isStar) accentDot else dotColor,
                            radius = if (isStar) 2.2.dp.toPx() else 1.3.dp.toPx(),
                            center = Offset(x, y)
                        )
                        if ((row + col) % 6 == 0) {
                            val r = 4.dp.toPx()
                            drawLine(
                                color = dotColor,
                                start = Offset(x - r, y),
                                end = Offset(x + r, y),
                                strokeWidth = 0.8.dp.toPx()
                            )
                            drawLine(
                                color = dotColor,
                                start = Offset(x, y - r),
                                end = Offset(x, y + r),
                                strokeWidth = 0.8.dp.toPx()
                            )
                        }
                        x += step
                        col++
                    }
                    y += step
                    row++
                }
            }

            ChatWallpaperIds.WARM_SAND -> {
                val brush = if (darkTheme) {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF19130F), Color(0xFF211812), Color(0xFF151210)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFFF6EFE4), Color(0xFFEFE5D6), Color(0xFFF7F1E7)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                }
                drawRect(brush = brush)
                val dotColor = if (darkTheme) Color(0xFFD97706).copy(alpha = 0.045f)
                else Color(0xFFB45309).copy(alpha = 0.035f)
                val spacing = 28.dp.toPx()
                var row = 0
                var y = spacing * 0.5f
                while (y < h) {
                    var x = if (row % 2 == 0) spacing * 0.4f else spacing * 0.9f
                    while (x < w) {
                        drawCircle(
                            color = dotColor,
                            radius = 1.6.dp.toPx(),
                            center = Offset(x, y)
                        )
                        x += spacing
                    }
                    y += spacing
                    row++
                }
            }

            ChatWallpaperIds.OCEAN_GRID -> {
                val brush = if (darkTheme) {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF091822), Color(0xFF0C2230), Color(0xFF0A141C)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFFE6F3F9), Color(0xFFF0F8FC), Color(0xFFDDF0F8)),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    )
                }
                drawRect(brush = brush)
                val gridColor = if (darkTheme) Color(0xFF38BDF8).copy(alpha = 0.035f)
                else Color(0xFF0284C7).copy(alpha = 0.03f)
                val step = 36.dp.toPx()
                val stroke = 0.9.dp.toPx()
                var x = step
                while (x < w) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = stroke)
                    x += step
                }
                var y = step
                while (y < h) {
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = stroke)
                    y += step
                }
            }

            ChatWallpaperIds.BOTANICAL_WAVES -> {
                val brush = if (darkTheme) {
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0B1914), Color(0xFF10221A), Color(0xFF0A1512))
                    )
                } else {
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFFEBF4EB), Color(0xFFF4F8F2), Color(0xFFE3EFE4))
                    )
                }
                drawRect(brush = brush)
                val waveColor = if (darkTheme) Color(0xFF4ADE80).copy(alpha = 0.07f)
                else Color(0xFF15803D).copy(alpha = 0.06f)
                val waveStep = 44.dp.toPx()
                val amplitude = 12.dp.toPx()
                var baseY = waveStep * 0.5f
                while (baseY < h + waveStep) {
                    val path = Path()
                    var x = 0f
                    path.moveTo(0f, baseY)
                    while (x <= w) {
                        val yOffset = sin((x / w) * 4f * PI.toFloat()) * amplitude
                        path.lineTo(x, baseY + yOffset)
                        x += 12.dp.toPx()
                    }
                    drawPath(
                        path = path,
                        color = waveColor,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                    baseY += waveStep
                }
            }

            ChatWallpaperIds.SOLID_MINIMAL -> {
                drawRect(color = chatPalette.chatCanvas)
            }

            else -> {
                // DOODLE_CLASSIC: WhatsApp-style light organic geometric doodles over classic dark/light canvas
                val baseColor = if (darkTheme) WhatsAppDarkBg else WhatsAppLightBg
                drawRect(color = baseColor)
                val doodleColor = if (darkTheme) {
                    Color(0xFF8696A0).copy(alpha = 0.035f)
                } else {
                    Color(0xFF54656F).copy(alpha = 0.032f)
                }
                val cell = 64.dp.toPx()
                val stroke = Stroke(width = 1.25.dp.toPx())
                var row = 0
                var y = cell * 0.35f
                while (y < h + cell) {
                    var col = 0
                    var x = if (row % 2 == 0) cell * 0.3f else cell * 0.75f
                    while (x < w + cell) {
                        val kind = (row * 3 + col * 5) % 5
                        val angle = ((row * 17 + col * 29) % 50) - 25f
                        rotate(degrees = angle, pivot = Offset(x, y)) {
                            when (kind) {
                                0 -> {
                                    // Mini chat bubble doodle
                                    drawRoundRect(
                                        color = doodleColor,
                                        topLeft = Offset(x - 10.dp.toPx(), y - 7.dp.toPx()),
                                        size = Size(20.dp.toPx(), 14.dp.toPx()),
                                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                                        style = stroke
                                    )
                                }
                                1 -> {
                                    // Concentric pulse circle
                                    drawCircle(
                                        color = doodleColor,
                                        radius = 8.dp.toPx(),
                                        center = Offset(x, y),
                                        style = stroke
                                    )
                                    drawCircle(
                                        color = doodleColor,
                                        radius = 3.dp.toPx(),
                                        center = Offset(x, y),
                                        style = stroke
                                    )
                                }
                                2 -> {
                                    // Wireless arc / signal doodle
                                    drawArc(
                                        color = doodleColor,
                                        startAngle = -140f,
                                        sweepAngle = 100f,
                                        useCenter = false,
                                        topLeft = Offset(x - 10.dp.toPx(), y - 10.dp.toPx()),
                                        size = Size(20.dp.toPx(), 20.dp.toPx()),
                                        style = stroke
                                    )
                                    drawArc(
                                        color = doodleColor,
                                        startAngle = -140f,
                                        sweepAngle = 100f,
                                        useCenter = false,
                                        topLeft = Offset(x - 5.dp.toPx(), y - 5.dp.toPx()),
                                        size = Size(10.dp.toPx(), 10.dp.toPx()),
                                        style = stroke
                                    )
                                }
                                3 -> {
                                    // Soft diamond / spark
                                    val r = 8.dp.toPx()
                                    val path = Path().apply {
                                        moveTo(x, y - r)
                                        lineTo(x + r, y)
                                        lineTo(x, y + r)
                                        lineTo(x - r, y)
                                        close()
                                    }
                                    drawPath(path = path, color = doodleColor, style = stroke)
                                }
                                else -> {
                                    // Crescent / moon or note curve
                                    drawArc(
                                        color = doodleColor,
                                        startAngle = 25f,
                                        sweepAngle = 220f,
                                        useCenter = false,
                                        topLeft = Offset(x - 8.dp.toPx(), y - 8.dp.toPx()),
                                        size = Size(16.dp.toPx(), 16.dp.toPx()),
                                        style = stroke
                                    )
                                }
                            }
                        }
                        x += cell
                        col++
                    }
                    y += cell
                    row++
                }
            }
        }
    }
}

@Composable
fun ChatWallpaperPickerDialog(
    currentWallpaperId: String,
    customImagePath: String?,
    isDarkTheme: Boolean,
    onSelectPreset: (String) -> Unit,
    onSelectCustomImage: (Uri) -> Unit,
    onDismiss: () -> Unit,
    dialogTitle: String = stringResource(R.string.chat_wallpaper_title),
    isHomePreview: Boolean = false
) {
    val context = LocalContext.current
    val chatPalette = LocalChatPalette.current
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        LanAppContainer.getInstance(context).authLockManager.finishMediaPick()
        if (uri != null) {
            onSelectCustomImage(uri)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wallpaper,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = dialogTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel))
                    }
                }

                // Live Preview Box: either Home/Contacts rows or Chat bubbles
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    ChatWallpaperBackground(
                        wallpaperId = currentWallpaperId,
                        customImagePath = customImagePath,
                        darkTheme = isDarkTheme,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isHomePreview) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDarkTheme) 0.72f else 0.84f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF00A884))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "غرفة فريق العمل",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "جاهزون للاجتماع المحلي الآن",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF25D366)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("2", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDarkTheme) 0.72f else 0.84f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF3B82F6))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "أحمد • متصل عبر LAN",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "تم استلام الملف بنجاح",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Surface(
                                color = chatPalette.incomingBubble,
                                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 14.dp),
                                modifier = Modifier.align(Alignment.Start)
                            ) {
                                Text(
                                    text = "أهلاً! هذه معاينة لخلفية الدردشة ✨",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = chatPalette.onIncomingBubble,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                            Surface(
                                color = chatPalette.outgoingBubble,
                                shape = RoundedCornerShape(topStart = 14.dp, topEnd = 4.dp, bottomStart = 14.dp, bottomEnd = 14.dp),
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(
                                    text = "جميلة ومريحة للعين في الشبكة المحلية!",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = chatPalette.onOutgoingBubble,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                ) {
                    items(ChatWallpaperPresets, key = { it.id }) { preset ->
                        val selected = currentWallpaperId == preset.id
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectPreset(preset.id) }
                                .padding(2.dp)
                                .testTag("wallpaper_preset_${preset.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                            ) {
                                ChatWallpaperBackground(
                                    wallpaperId = preset.id,
                                    customImagePath = null,
                                    darkTheme = isDarkTheme,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(5.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = preset.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Tile for custom image if already picked
                    val hasCustom = !customImagePath.isNullOrBlank() && File(customImagePath).exists()
                    if (hasCustom) {
                        item(key = ChatWallpaperIds.CUSTOM_IMAGE) {
                            val selected = currentWallpaperId == ChatWallpaperIds.CUSTOM_IMAGE
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectPreset(ChatWallpaperIds.CUSTOM_IMAGE) }
                                    .padding(2.dp)
                                    .testTag("wallpaper_preset_custom")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(74.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                ) {
                                    ChatWallpaperBackground(
                                        wallpaperId = ChatWallpaperIds.CUSTOM_IMAGE,
                                        customImagePath = customImagePath,
                                        darkTheme = isDarkTheme,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(5.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "صورتي",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            LanAppContainer.getInstance(context).authLockManager.startMediaPick()
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_wallpaper_gallery_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.choose_from_gallery),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text("تم")
                    }
                }
            }
        }
    }
}
