package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Help
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.audio.CustomToneConfig
import com.example.data.audio.SanadToneSynthesizer
import com.example.data.audio.ToneSourceMode
import com.example.data.local.PeerEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class StatusAudienceMode(val key: String, val labelAr: String) {
    ALL_CONTACTS("ALL_CONTACTS", "جهات اتصالي"),
    CONTACTS_EXCEPT("CONTACTS_EXCEPT", "جهات اتصالي باستثناء..."),
    ONLY_SHARE_WITH("ONLY_SHARE_WITH", "المشاركة فقط مع..."),
    CLOSE_FRIENDS("CLOSE_FRIENDS", "الأصدقاء المقربون");

    companion object {
        fun fromKey(key: String?): StatusAudienceMode =
            values().firstOrNull { it.key == key } ?: ALL_CONTACTS
    }
}

data class StatusQuestionAnswerItem(
    val answerId: String,
    val respondentId: String,
    val respondentName: String,
    val answerText: String,
    val timestamp: Long,
    val isFavorite: Boolean
)

data class StatusDrawingPath(
    val colorArgb: Int,
    val strokeWidthDp: Float,
    val points: List<Pair<Float, Float>>
)

enum class StatusOverlayKind {
    TEXT,
    STICKER,
    SHAPE,
    CLOCK,
    LOCATION,
    QUESTION,
    PHOTO_BADGE
}

data class StatusOverlayItem(
    val id: String,
    val kind: StatusOverlayKind,
    val text: String,
    val xFraction: Float = 0.5f,
    val yFraction: Float = 0.45f,
    val colorArgb: Int = 0xFFFFFFFF.toInt(),
    val hasHighlightBg: Boolean = false,
    val alignCenter: Boolean = true,
    val extra: String = ""
)

data class StatusVisualDocument(
    val paths: List<StatusDrawingPath> = emptyList(),
    val overlays: List<StatusOverlayItem> = emptyList(),
    val fontStyleIndex: Int = 0
)

data class OfflineMusicTrack(
    val id: String,
    val titleAr: String,
    val artistAr: String,
    val category: String,
    val presetKey: String,
    val pitchHz: Int,
    val tempoBpm: Int,
    val durationText: String,
    val localFilePath: String? = null
)

object OfflineMusicCatalog {

    val CATEGORIES: List<String> = listOf(
        "الاقتراحات",
        "الحالة المزاجية",
        "النوع",
        "المميزة بنجمة"
    )

    val BUILTIN_TRACKS: List<OfflineMusicTrack> = listOf(
        OfflineMusicTrack("trk_calm_chime", "نسيم الفجر الهادئ", "ألحان سند المحلية", "الاقتراحات", "calm_chime", 523, 96, "0:12"),
        OfflineMusicTrack("trk_warm_bell", "أجراس دافئة", "ألحان سند المحلية", "الاقتراحات", "warm_bell", 494, 104, "0:14"),
        OfflineMusicTrack("trk_classic_ring", "إيقاع متناغم", "ألحان سند المحلية", "الحالة المزاجية", "classic_ring", 587, 114, "0:11"),
        OfflineMusicTrack("trk_clean_tone", "صفاء ذهني", "ألحان سند المحلية", "الحالة المزاجية", "clean_tone", 659, 120, "0:10"),
        OfflineMusicTrack("trk_double_chime", "نغمة مسائية لطيفة", "ألحان سند المحلية", "النوع", "double_chime", 784, 128, "0:09"),
        OfflineMusicTrack("trk_crystal_ping", "إيقاع كريستالي", "ألحان سند المحلية", "النوع", "crystal_ping", 932, 118, "0:08"),
        OfflineMusicTrack("trk_urgent_pulse", "نبض نشيط", "ألحان سند المحلية", "النوع", "urgent_pulse", 698, 140, "0:10")
    )

    fun resolveOrSynthesizeAudioFile(cacheDir: File, track: OfflineMusicTrack): File {
        val localPath = track.localFilePath?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (localPath != null && localPath.exists() && localPath.length() > 64L) {
            return localPath
        }
        val outFile = File(cacheDir, "music_${track.id}.wav")
        if (outFile.exists() && outFile.length() > 64L) return outFile
        val config = CustomToneConfig(
            isCallTone = true,
            enabled = true,
            sourceMode = ToneSourceMode.GENERATED,
            presetKey = track.presetKey,
            pitchHz = track.pitchHz,
            tempoBpm = track.tempoBpm,
            repeatCount = 2,
            customName = track.titleAr
        )
        return SanadToneSynthesizer.writeToneWavFile(outFile, config)
    }
}

object StatusJsonCodec {

    fun encodeVisualDocument(doc: StatusVisualDocument): String {
        val root = JSONObject()
        root.put("fontStyleIndex", doc.fontStyleIndex)

        val pathsArray = JSONArray()
        doc.paths.forEach { path ->
            val pathObj = JSONObject().apply {
                put("colorArgb", path.colorArgb)
                put("strokeWidthDp", path.strokeWidthDp.toDouble())
                val pts = JSONArray()
                path.points.forEach { (x, y) ->
                    pts.put(JSONArray().put(x.toDouble()).put(y.toDouble()))
                }
                put("points", pts)
            }
            pathsArray.put(pathObj)
        }
        root.put("paths", pathsArray)

        val overlaysArray = JSONArray()
        doc.overlays.forEach { ov ->
            overlaysArray.put(
                JSONObject().apply {
                    put("id", ov.id)
                    put("kind", ov.kind.name)
                    put("text", ov.text)
                    put("x", ov.xFraction.toDouble())
                    put("y", ov.yFraction.toDouble())
                    put("colorArgb", ov.colorArgb)
                    put("bg", ov.hasHighlightBg)
                    put("center", ov.alignCenter)
                    put("extra", ov.extra)
                }
            )
        }
        root.put("overlays", overlaysArray)
        return root.toString()
    }

    fun decodeVisualDocument(raw: String?): StatusVisualDocument {
        if (raw.isNullOrBlank() || raw == "[]") return StatusVisualDocument()
        return runCatching {
            val trimmed = raw.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                return@runCatching StatusVisualDocument(overlays = decodeOverlaysArray(arr))
            }
            val root = JSONObject(trimmed)
            val fontIdx = root.optInt("fontStyleIndex", 0)
            val paths = mutableListOf<StatusDrawingPath>()
            val pathsArr = root.optJSONArray("paths")
            if (pathsArr != null) {
                for (i in 0 until pathsArr.length()) {
                    val obj = pathsArr.optJSONObject(i) ?: continue
                    val color = obj.optInt("colorArgb", 0xFFFFFFFF.toInt())
                    val width = obj.optDouble("strokeWidthDp", 6.0).toFloat()
                    val ptsArr = obj.optJSONArray("points") ?: continue
                    val pts = mutableListOf<Pair<Float, Float>>()
                    for (j in 0 until ptsArr.length()) {
                        val pt = ptsArr.optJSONArray(j) ?: continue
                        if (pt.length() >= 2) {
                            pts += pt.optDouble(0, 0.0).toFloat() to pt.optDouble(1, 0.0).toFloat()
                        }
                    }
                    if (pts.isNotEmpty()) {
                        paths += StatusDrawingPath(color, width, pts)
                    }
                }
            }
            val overlays = decodeOverlaysArray(root.optJSONArray("overlays"))
            StatusVisualDocument(paths = paths, overlays = overlays, fontStyleIndex = fontIdx)
        }.getOrDefault(StatusVisualDocument())
    }

    private fun decodeOverlaysArray(arr: JSONArray?): List<StatusOverlayItem> {
        if (arr == null) return emptyList()
        val list = mutableListOf<StatusOverlayItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val kind = runCatching {
                StatusOverlayKind.valueOf(obj.optString("kind", StatusOverlayKind.TEXT.name))
            }.getOrDefault(StatusOverlayKind.TEXT)
            list += StatusOverlayItem(
                id = obj.optString("id", "ov_$i"),
                kind = kind,
                text = obj.optString("text", ""),
                xFraction = obj.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                yFraction = obj.optDouble("y", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                colorArgb = obj.optInt("colorArgb", 0xFFFFFFFF.toInt()),
                hasHighlightBg = obj.optBoolean("bg", false),
                alignCenter = obj.optBoolean("center", true),
                extra = obj.optString("extra", "")
            )
        }
        return list
    }

    fun parseQuestionAnswers(rawJson: String?): List<StatusQuestionAnswerItem> {
        if (rawJson.isNullOrBlank() || rawJson == "[]") return emptyList()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val text = obj.optString("answerText", "").trim()
                    if (text.isEmpty()) continue
                    add(
                        StatusQuestionAnswerItem(
                            answerId = obj.optString("answerId", "ans_$i"),
                            respondentId = obj.optString("respondentId", ""),
                            respondentName = obj.optString("respondentName", "متصل محلي"),
                            answerText = text,
                            timestamp = obj.optLong("timestamp", 0L),
                            isFavorite = obj.optBoolean("isFavorite", false)
                        )
                    )
                }
            }.sortedByDescending { it.timestamp }
        }.getOrDefault(emptyList())
    }

    fun parseAudiencePeerIds(rawJson: String?): Set<String> {
        if (rawJson.isNullOrBlank() || rawJson == "[]") return emptySet()
        return runCatching {
            val arr = JSONArray(rawJson)
            buildSet {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim()
                    if (id.isNotEmpty()) add(id)
                }
            }
        }.getOrDefault(emptySet())
    }

    fun formatAudienceSummary(modeKey: String, peerIdsCount: Int): String {
        return when (StatusAudienceMode.fromKey(modeKey)) {
            StatusAudienceMode.ALL_CONTACTS -> "جهات اتصالي"
            StatusAudienceMode.CONTACTS_EXCEPT ->
                if (peerIdsCount > 0) "باستثناء $peerIdsCount" else "جهات اتصالي باستثناء..."
            StatusAudienceMode.ONLY_SHARE_WITH ->
                if (peerIdsCount > 0) "فقط مع $peerIdsCount" else "المشاركة فقط مع..."
            StatusAudienceMode.CLOSE_FRIENDS ->
                if (peerIdsCount > 0) "الأصدقاء المقربون ($peerIdsCount)" else "الأصدقاء المقربون"
        }
    }

    fun formatArabicClockTime(nowMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("h:mm a", Locale("ar"))
        return formatter.format(Date(nowMillis))
    }

    fun formatCompactDuration(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    fun formatMegabytesArabic(bytes: Long): String {
        if (bytes <= 0L) return "0.1 م.ب"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 0.1) {
            String.format(Locale.US, "%.1f م.ب", mb)
        } else {
            val kb = (bytes / 1024L).coerceAtLeast(1L)
            "$kb ك.ب"
        }
    }

    fun rainbowColorAtFraction(fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        if (f <= 0.10f) return 0xFFFFFFFF.toInt()
        val hue = ((f - 0.10f) / 0.90f * 360f).coerceIn(0f, 359f)
        return android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.92f, 0.98f))
    }
}

@Composable
fun StatusCanvasVisualLayer(
    document: StatusVisualDocument,
    liveStroke: StatusDrawingPath? = null,
    isDraggable: Boolean = false,
    onMoveOverlay: ((String, Float, Float) -> Unit)? = null,
    onTapOverlay: ((StatusOverlayItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val allPaths = if (liveStroke != null) document.paths + liveStroke else document.paths
            allPaths.forEach { stroke ->
                if (stroke.points.size == 1) {
                    val p = stroke.points.first()
                    drawCircle(
                        color = Color(stroke.colorArgb),
                        radius = (stroke.strokeWidthDp.dp.toPx()) / 2f,
                        center = Offset(p.first * size.width, p.second * size.height)
                    )
                } else if (stroke.points.size > 1) {
                    val path = Path().apply {
                        val first = stroke.points.first()
                        moveTo(first.first * size.width, first.second * size.height)
                        for (i in 1 until stroke.points.size) {
                            val pt = stroke.points[i]
                            lineTo(pt.first * size.width, pt.second * size.height)
                        }
                    }
                    drawPath(
                        path = path,
                        color = Color(stroke.colorArgb),
                        style = Stroke(
                            width = stroke.strokeWidthDp.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }

        document.overlays.forEach { item ->
            val dragMod = if (isDraggable && onMoveOverlay != null) {
                Modifier.pointerInput(item.id) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val nextX = (item.xFraction + dragAmount.x / widthPx).coerceIn(0.08f, 0.92f)
                        val nextY = (item.yFraction + dragAmount.y / heightPx).coerceIn(0.08f, 0.92f)
                        onMoveOverlay(item.id, nextX, nextY)
                    }
                }
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (item.xFraction * widthPx).roundToInt() - 90,
                            y = (item.yFraction * heightPx).roundToInt() - 40
                        )
                    }
                    .then(dragMod)
            ) {
                StatusOverlayBadge(
                    item = item,
                    fontStyleIndex = document.fontStyleIndex,
                    onTap = onTapOverlay
                )
            }
        }
    }
}

@Composable
private fun StatusOverlayBadge(
    item: StatusOverlayItem,
    fontStyleIndex: Int,
    onTap: ((StatusOverlayItem) -> Unit)?
) {
    val tapModifier = Modifier

    when (item.kind) {
        StatusOverlayKind.TEXT -> {
            val fontFamily = when (fontStyleIndex % 3) {
                1 -> FontFamily.Serif
                2 -> FontFamily.Monospace
                else -> MaterialTheme.typography.titleLarge.fontFamily
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (item.hasHighlightBg) Color.White else Color.Black.copy(alpha = 0.25f),
                modifier = tapModifier
            ) {
                Text(
                    text = item.text,
                    color = if (item.hasHighlightBg) Color(0xFF0F172A) else Color(item.colorArgb),
                    fontFamily = fontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    textAlign = if (item.alignCenter) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
        StatusOverlayKind.STICKER -> {
            Text(
                text = item.text,
                fontSize = 42.sp,
                modifier = tapModifier.padding(4.dp)
            )
        }
        StatusOverlayKind.CLOCK -> {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                shadowElevation = 4.dp,
                modifier = tapModifier
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AnalogMiniClock(modifier = Modifier.size(32.dp))
                    Text(
                        text = item.text.ifBlank { StatusJsonCodec.formatArabicClockTime() },
                        color = Color(0xFF0F172A),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
        StatusOverlayKind.LOCATION -> {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 4.dp,
                modifier = tapModifier
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = Color(0xFF00A884),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = item.text,
                        color = Color(0xFF0F172A),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
        StatusOverlayKind.SHAPE -> {
            val shapeColor = Color(0xFF25D366)
            when (item.extra) {
                "CIRCLE" -> Box(
                    modifier = tapModifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(Color.Transparent)
                        .padding(3.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(color = shapeColor, style = Stroke(width = 6.dp.toPx()))
                    }
                }
                "SQUARE" -> Box(modifier = tapModifier.size(74.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(color = shapeColor, style = Stroke(width = 6.dp.toPx()))
                    }
                }
                "ARROW" -> Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.25f),
                    modifier = tapModifier
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = shapeColor,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(44.dp)
                    )
                }
                else -> Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFFF0FDF4),
                    border = BorderStroke(3.dp, shapeColor),
                    modifier = tapModifier
                ) {
                    Text(
                        text = item.text.ifBlank { "💬" },
                        color = Color(0xFF065F46),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
        StatusOverlayKind.QUESTION -> {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.White,
                shadowElevation = 6.dp,
                modifier = tapModifier
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Help,
                        contentDescription = null,
                        tint = Color(0xFF00A884),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = item.text,
                        color = Color(0xFF0F172A),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
        StatusOverlayKind.PHOTO_BADGE -> {
            val file = File(item.extra)
            Surface(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(2.dp, Color.White),
                shadowElevation = 6.dp,
                modifier = tapModifier.size(92.dp)
            ) {
                if (file.exists()) {
                    AsyncImage(
                        model = file,
                        contentDescription = item.text,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1E293B)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Photo,
                            contentDescription = null,
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AnalogMiniClock(modifier: Modifier = Modifier) {
    val cal = Calendar.getInstance()
    val hour = (cal.get(Calendar.HOUR) % 12) + cal.get(Calendar.MINUTE) / 60f
    val minute = cal.get(Calendar.MINUTE).toFloat()
    Canvas(modifier = modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color = Color(0xFFF8FAFC), radius = r, center = c)
        drawCircle(color = Color(0xFF334155), radius = r, center = c, style = Stroke(width = 1.5.dp.toPx()))

        val hourRad = Math.toRadians((hour * 30.0) - 90.0)
        val minRad = Math.toRadians((minute * 6.0) - 90.0)
        drawLine(
            color = Color(0xFF0F172A),
            start = c,
            end = Offset(
                c.x + (r * 0.48f * cos(hourRad)).toFloat(),
                c.y + (r * 0.48f * sin(hourRad)).toFloat()
            ),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFFEF4444),
            start = c,
            end = Offset(
                c.x + (r * 0.72f * cos(minRad)).toFloat(),
                c.y + (r * 0.72f * sin(minRad)).toFloat()
            ),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

fun resolveAudienceIdsForSelection(
    mode: StatusAudienceMode,
    excludedIds: Set<String>,
    includedIds: Set<String>,
    closeFriendsIds: Set<String>,
    allPeers: List<PeerEntity>
): List<String> {
    val validIds = allPeers.map { it.deviceId }.toSet()
    return when (mode) {
        StatusAudienceMode.ALL_CONTACTS -> emptyList()
        StatusAudienceMode.CONTACTS_EXCEPT -> excludedIds.filter { it in validIds || excludedIds.contains(it) }
        StatusAudienceMode.ONLY_SHARE_WITH -> includedIds.filter { it in validIds || includedIds.contains(it) }
        StatusAudienceMode.CLOSE_FRIENDS -> closeFriendsIds.filter { it in validIds || closeFriendsIds.contains(it) }
    }
}
