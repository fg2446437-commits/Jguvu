package com.example.data.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.min

enum class AiImageDesignStyle(val titleAr: String, val subtitleAr: String) {
    ENHANCE(
        titleAr = "تحسين الجودة والوضوح",
        subtitleAr = "موازنة الإضاءة والألوان وزيادة التباين والدقة"
    ),
    STUDIO_BACKDROP(
        titleAr = "خلفية استوديو احترافية",
        subtitleAr = "تدرج ضوئي ناعم وعزل محيطي لإبراز العنصر"
    ),
    ELEGANT_FRAME(
        titleAr = "بطاقة وتصميم عصري",
        subtitleAr = "إطار مصقول وشعار تصميمي أنيق بلمسات مرتبة"
    ),
    VIBRANT_ART(
        titleAr = "نمط فني وسينمائي",
        subtitleAr = "ألوان ديناميكية غنية ومظهر بصري متألق"
    )
}

data class AiImageDesignResult(
    val outputBitmap: Bitmap,
    val localFile: File,
    val contentUri: Uri?,
    val styleApplied: AiImageDesignStyle,
    val description: String
)

object AiImageDesignEngine {

    fun determineStyleFromPrompt(prompt: String): AiImageDesignStyle {
        val p = LocalGeminiEngine.normalizeArabic(prompt)
        return when {
            p.contains("خلفي") || p.contains("استوديو") || p.contains("عزل") || p.contains("بورتريه") -> {
                AiImageDesignStyle.STUDIO_BACKDROP
            }
            p.contains("بطاق") || p.contains("شعار") || p.contains("ملصق") || p.contains("اطار") ||
                p.contains("كرت") || p.contains("تصميم") -> {
                AiImageDesignStyle.ELEGANT_FRAME
            }
            p.contains("فني") || p.contains("سينمائ") || p.contains("ستايل") || p.contains("نمط") -> {
                AiImageDesignStyle.VIBRANT_ART
            }
            else -> AiImageDesignStyle.ENHANCE
        }
    }

    fun processImageDesign(
        context: Context,
        inputUri: Uri,
        style: AiImageDesignStyle,
        customPrompt: String = ""
    ): AiImageDesignResult? {
        val original = decodeSampledBitmapFromUri(context, inputUri, maxDim = 1600) ?: return null
        return processBitmap(context, original, style, customPrompt)
    }

    fun processBitmap(
        context: Context,
        original: Bitmap,
        style: AiImageDesignStyle,
        customPrompt: String = ""
    ): AiImageDesignResult {
        val width = original.width
        val height = original.height

        val processedBitmap = when (style) {
            AiImageDesignStyle.ENHANCE -> applyEnhancement(original)
            AiImageDesignStyle.STUDIO_BACKDROP -> applyStudioBackdrop(original)
            AiImageDesignStyle.ELEGANT_FRAME -> applyElegantFrame(original, customPrompt)
            AiImageDesignStyle.VIBRANT_ART -> applyVibrantArt(original)
        }

        val dir = File(context.filesDir, "ai_creations").apply { if (!exists()) mkdirs() }
        val fileName = "ai_art_${System.currentTimeMillis()}_${style.name.lowercase()}.jpg"
        val outputFile = File(dir, fileName)
        FileOutputStream(outputFile).use { fos ->
            processedBitmap.compress(Bitmap.CompressFormat.JPEG, 94, fos)
        }

        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outputFile)
        }.getOrNull()

        val descriptionText = when (style) {
            AiImageDesignStyle.ENHANCE ->
                "تم تحسين وضوح الصورة، تعزيز تباين الإضاءة، وضبط التدرج اللوني بدقة عالية."
            AiImageDesignStyle.STUDIO_BACKDROP ->
                "تم تطبيق خلفية استوديو ناعمة وتدرج إضاءة محيطي احترافي يبرز عناصر الصورة."
            AiImageDesignStyle.ELEGANT_FRAME ->
                "تمت صياغة الصورة كبطاقة تصميمية حديثة مع إطار متناسق وشعار «سند» الأنيق."
            AiImageDesignStyle.VIBRANT_ART ->
                "تم تطبيق نمط بصري سينمائي غني بالألوان المشبعة وتأثير التباين الفني الحديث."
        }

        return AiImageDesignResult(
            outputBitmap = processedBitmap,
            localFile = outputFile,
            contentUri = contentUri,
            styleApplied = style,
            description = descriptionText
        )
    }

    private fun applyEnhancement(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // Contrast + Saturation boost matrix
        val cm = ColorMatrix()
        // Saturation 1.25f
        cm.setSaturation(1.25f)

        // Contrast +18%
        val contrast = 1.18f
        val translate = (-0.5f * contrast + 0.5f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(contrastMatrix)
        paint.colorFilter = ColorMatrixColorFilter(cm)

        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun applyStudioBackdrop(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Draw enhanced source first
        val enhanced = applyEnhancement(src)
        canvas.drawBitmap(enhanced, 0f, 0f, null)

        // Add soft radial studio vignette spotlight overlay
        val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = w / 2f
        val cy = h / 2f
        val radius = (min(w, h) * 0.85f).coerceAtLeast(100f)

        val radialShader = RadialGradient(
            cx, cy, radius,
            intArrayOf(
                Color.argb(0, 0, 0, 0),
                Color.argb(40, 10, 25, 20),
                Color.argb(140, 5, 12, 10)
            ),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        vignettePaint.shader = radialShader
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vignettePaint)

        // Add soft top & bottom ambient light gradient
        val ambientPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val linearShader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.argb(60, 16, 185, 129),
                Color.TRANSPARENT,
                Color.argb(80, 5, 15, 10)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        ambientPaint.shader = linearShader
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), ambientPaint)

        return out
    }

    private fun applyElegantFrame(src: Bitmap, customPrompt: String): Bitmap {
        val srcW = src.width
        val srcH = src.height

        // Add 6% border for elegant card canvas
        val pad = (min(srcW, srcH) * 0.055f).toInt().coerceAtLeast(24)
        val outW = srcW + pad * 2
        val outH = srcH + pad * 2 + (pad * 1.4f).toInt()

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Dark elegant studio card background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val bgShader = LinearGradient(
            0f, 0f, outW.toFloat(), outH.toFloat(),
            intArrayOf(
                Color.parseColor("#0F172A"),
                Color.parseColor("#1E293B"),
                Color.parseColor("#090D16")
            ),
            null,
            Shader.TileMode.CLAMP
        )
        bgPaint.shader = bgShader
        canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), bgPaint)

        // 2. Draw refined source image
        val enhanced = applyEnhancement(src)
        canvas.drawBitmap(enhanced, pad.toFloat(), pad.toFloat(), null)

        // 3. Subtle emerald-gold accent border around photo
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (pad * 0.09f).coerceIn(3f, 8f)
            color = Color.parseColor("#10B981")
            alpha = 190
        }
        canvas.drawRect(
            pad.toFloat(),
            pad.toFloat(),
            (pad + srcW).toFloat(),
            (pad + srcH).toFloat(),
            borderPaint
        )

        // 4. Stylish bottom badge with clean Arabic typography
        val badgeText = if (customPrompt.isNotBlank() && customPrompt.length in 3..36) {
            customPrompt.trim()
        } else {
            "سند — Sanad Studio"
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (pad * 0.85f).coerceIn(24f, 48f)
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        val textY = outH - (pad * 0.7f)
        canvas.drawText(badgeText, outW / 2f, textY, textPaint)

        // Tiny accent dot
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#10B981")
        }
        val dotRadius = (textPaint.textSize * 0.18f).coerceIn(3f, 6f)
        val textBounds = Rect()
        textPaint.getTextBounds(badgeText, 0, badgeText.length, textBounds)
        val halfW = textBounds.width() / 2f
        canvas.drawCircle((outW / 2f) - halfW - dotRadius * 3f, textY - (textPaint.textSize * 0.28f), dotRadius, dotPaint)
        canvas.drawCircle((outW / 2f) + halfW + dotRadius * 3f, textY - (textPaint.textSize * 0.28f), dotRadius, dotPaint)

        return out
    }

    private fun applyVibrantArt(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        // Cinematic Warm Vibrant Matrix
        val cm = ColorMatrix(
            floatArrayOf(
                1.30f, 0.00f, 0.00f, 0.0f, 15f,
                0.00f, 1.22f, 0.00f, 0.0f, 10f,
                0.00f, 0.00f, 1.10f, 0.0f, -5f,
                0.00f, 0.00f, 0.00f, 1.0f, 0f
            )
        )
        cm.setSaturation(1.35f)
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(src, 0f, 0f, paint)

        // Soft warm cinematic highlight overlay
        val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val grad = LinearGradient(
            0f, 0f, src.width.toFloat(), src.height.toFloat(),
            intArrayOf(
                Color.argb(35, 245, 158, 11),
                Color.TRANSPARENT,
                Color.argb(45, 16, 185, 129)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        overlayPaint.shader = grad
        canvas.drawRect(0f, 0f, src.width.toFloat(), src.height.toFloat(), overlayPaint)

        return out
    }

    fun saveToGallery(context: Context, bitmap: Bitmap): Uri? {
        val filename = "Sanad_AI_${System.currentTimeMillis()}.jpg"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Sanad")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 96, os)
                }
            }
            uri
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "Sanad"
            ).apply { if (!exists()) mkdirs() }
            val file = File(dir, filename)
            FileOutputStream(file).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 96, fos)
            }
            Uri.fromFile(file)
        }
    }

    private fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return runCatching {
            var input: InputStream? = context.contentResolver.openInputStream(uri)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(input, null, options)
            input?.close()

            var inSampleSize = 1
            if (options.outHeight > maxDim || options.outWidth > maxDim) {
                val halfHeight = options.outHeight / 2
                val halfWidth = options.outWidth / 2
                while (halfHeight / inSampleSize >= maxDim && halfWidth / inSampleSize >= maxDim) {
                    inSampleSize *= 2
                }
            }

            options.inJustDecodeBounds = false
            options.inSampleSize = inSampleSize
            input = context.contentResolver.openInputStream(uri)
            val bmp = BitmapFactory.decodeStream(input, null, options)
            input?.close()
            bmp
        }.getOrNull()
    }
}
