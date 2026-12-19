package com.example.data.ai

import android.graphics.Bitmap
import android.net.Uri

data class GeneratedDocumentInfo(
    val localFilePath: String,
    val contentUri: Uri,
    val fileName: String,
    val fileSizeBytes: Long,
    val format: DocumentExportFormat,
    val mimeType: String
)

data class GeminiMessage(
    val id: String,
    val text: String,
    val isUser: Boolean,
    val isSecurityAlert: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val imageUri: Uri? = null,
    val localFilePath: String? = null,
    val outputBitmap: Bitmap? = null,
    val styleBadge: String? = null,
    val generatedDocument: GeneratedDocumentInfo? = null
)
