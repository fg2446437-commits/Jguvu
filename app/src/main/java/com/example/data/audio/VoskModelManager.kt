package com.example.data.audio

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

sealed class VoskModelSetupState {
    object Idle : VoskModelSetupState()
    object NotInstalled : VoskModelSetupState()
    data class Importing(val statusLabel: String) : VoskModelSetupState()
    data class Downloading(
        val progressPct: Int,
        val downloadedMb: Float,
        val totalMb: Float
    ) : VoskModelSetupState()
    object Extracting : VoskModelSetupState()
    data class Ready(val modelPath: String, val sizeMb: Long) : VoskModelSetupState()
    data class Error(val message: String) : VoskModelSetupState()
}

class VoskModelManager(private val context: Context) {

    private val _setupState = MutableStateFlow<VoskModelSetupState>(
        if (hasValidInstalledModel()) {
            val dir = getModelDirectory()
            VoskModelSetupState.Ready(dir.absolutePath, calculateDirectorySizeMb(dir))
        } else {
            VoskModelSetupState.Idle
        }
    )
    val setupState: StateFlow<VoskModelSetupState> = _setupState.asStateFlow()

    @Volatile
    private var downloadCancelled = false

    fun getModelDirectory(): File = File(context.filesDir, RELATIVE_ARABIC_MODEL_PATH)

    fun hasValidInstalledModel(): Boolean {
        val dir = getModelDirectory()
        return resolveActualModelRoot(dir) != null
    }

    fun refreshState(): Boolean {
        val dir = getModelDirectory()
        val resolved = resolveActualModelRoot(dir)
        return if (resolved != null) {
            if (resolved.absolutePath != dir.absolutePath) {
                promoteNestedModelDirectory(resolved, dir)
            }
            _setupState.value = VoskModelSetupState.Ready(
                modelPath = dir.absolutePath,
                sizeMb = calculateDirectorySizeMb(dir)
            )
            true
        } else {
            _setupState.value = VoskModelSetupState.Idle
            false
        }
    }

    fun cancelActiveOperation() {
        downloadCancelled = true
    }

    fun hasBundledAssetModel(): Boolean {
        val assetNames = runCatching { context.assets.list("") }.getOrNull() ?: return false
        return assetNames.any {
            (it.contains("vosk", ignoreCase = true) && it.endsWith(".zip", ignoreCase = true)) ||
                it.endsWith(".zip", ignoreCase = true)
        }
    }

    suspend fun autoInstallFromAssetsIfPresent(): Result<File> = withContext(Dispatchers.IO) {
        if (hasValidInstalledModel()) {
            val dir = getModelDirectory()
            val resolved = resolveActualModelRoot(dir) ?: dir
            _setupState.value = VoskModelSetupState.Ready(resolved.absolutePath, calculateDirectorySizeMb(resolved))
            return@withContext Result.success(resolved)
        }
        val assetNames = runCatching { context.assets.list("") }.getOrNull() ?: emptyArray()
        val matchingAsset = assetNames.find { it.contains("vosk", ignoreCase = true) && it.endsWith(".zip", ignoreCase = true) }
            ?: assetNames.find { it.endsWith(".zip", ignoreCase = true) }

        if (matchingAsset != null) {
            val stagingDir = File(context.filesDir, "vosk_models/staging_asset_${System.currentTimeMillis()}")
            try {
                stagingDir.mkdirs()
                _setupState.value = VoskModelSetupState.Extracting
                context.assets.open(matchingAsset).use { assetStream ->
                    extractZipSafely(BufferedInputStream(assetStream), stagingDir) { false }
                }
                val actualRoot = resolveActualModelRoot(stagingDir)
                    ?: throw IllegalArgumentException("Embedded asset model structure invalid")
                val finalDir = installValidatedModelFromStaging(actualRoot, stagingDir)
                _setupState.value = VoskModelSetupState.Ready(finalDir.absolutePath, calculateDirectorySizeMb(finalDir))
                return@withContext Result.success(finalDir)
            } catch (t: Throwable) {
                Log.w(TAG, "Bundled speech asset unpack skipped", t)
                stagingDir.deleteRecursively()
                _setupState.value = VoskModelSetupState.Idle
            }
        }

        _setupState.value = VoskModelSetupState.Idle
        Result.failure(IllegalStateException("Built-in system engine active"))
    }

    suspend fun autoInstallFromAssetsOrDownload(): Result<File> = autoInstallFromAssetsIfPresent()

    suspend fun deleteInstalledModel(): Boolean = withContext(Dispatchers.IO) {
        val deleted = getModelDirectory().deleteRecursively()
        _setupState.value = VoskModelSetupState.Idle
        deleted
    }

    suspend fun importFromDocumentTree(treeUri: Uri): Result<File> = withContext(Dispatchers.IO) {
        downloadCancelled = false
        val stagingDir = File(context.filesDir, "vosk_models/staging_tree_${System.currentTimeMillis()}")
        try {
            stagingDir.mkdirs()
            _setupState.value = VoskModelSetupState.Importing("جاري تجهيز حزمة الصوت محلياً…")

            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            var copiedCount = 0
            copyDocumentTreeRecursively(
                resolver = context.contentResolver,
                treeUri = treeUri,
                documentId = rootDocId,
                targetDir = stagingDir,
                depth = 0,
                onFileCopied = { name ->
                    copiedCount++
                    _setupState.value = VoskModelSetupState.Importing("تهيئة ($copiedCount): $name")
                }
            )

            val actualRoot = resolveActualModelRoot(stagingDir)
                ?: throw IllegalArgumentException("المجلد المختار غير مكتمل.")

            val finalDir = installValidatedModelFromStaging(actualRoot, stagingDir)
            _setupState.value = VoskModelSetupState.Ready(
                modelPath = finalDir.absolutePath,
                sizeMb = calculateDirectorySizeMb(finalDir)
            )
            Result.success(finalDir)
        } catch (ce: CancellationException) {
            stagingDir.deleteRecursively()
            refreshState()
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Failed preparing Vosk model folder", t)
            stagingDir.deleteRecursively()
            _setupState.value = VoskModelSetupState.Idle
            Result.failure(t)
        }
    }

    suspend fun importFromZipUri(zipUri: Uri): Result<File> = withContext(Dispatchers.IO) {
        downloadCancelled = false
        val stagingDir = File(context.filesDir, "vosk_models/staging_zip_${System.currentTimeMillis()}")
        try {
            stagingDir.mkdirs()
            _setupState.value = VoskModelSetupState.Extracting

            context.contentResolver.openInputStream(zipUri)?.use { rawStream ->
                extractZipSafely(BufferedInputStream(rawStream), stagingDir) {
                    downloadCancelled
                }
            } ?: throw IllegalStateException("تعذر قراءة الملف المختار.")

            val actualRoot = resolveActualModelRoot(stagingDir)
                ?: throw IllegalArgumentException("الملف المختار غير مكتمل.")

            val finalDir = installValidatedModelFromStaging(actualRoot, stagingDir)
            _setupState.value = VoskModelSetupState.Ready(
                modelPath = finalDir.absolutePath,
                sizeMb = calculateDirectorySizeMb(finalDir)
            )
            Result.success(finalDir)
        } catch (ce: CancellationException) {
            stagingDir.deleteRecursively()
            refreshState()
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Failed preparing Vosk model zip", t)
            stagingDir.deleteRecursively()
            _setupState.value = VoskModelSetupState.Idle
            Result.failure(t)
        }
    }

    suspend fun downloadOfficialArabicModel(
        @Suppress("UNUSED_PARAMETER") modelUrl: String = ""
    ): Result<File> = autoInstallFromAssetsIfPresent()

    private fun installValidatedModelFromStaging(actualRoot: File, stagingDir: File): File {
        val targetDir = getModelDirectory()
        targetDir.parentFile?.mkdirs()
        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        val moved = actualRoot.renameTo(targetDir)
        if (!moved) {
            actualRoot.copyRecursively(targetDir, overwrite = true)
        }
        if (stagingDir.exists()) {
            stagingDir.deleteRecursively()
        }
        return targetDir
    }

    private fun promoteNestedModelDirectory(nestedDir: File, targetDir: File) {
        val tempPromote = File(targetDir.parentFile, "promote_${System.currentTimeMillis()}")
        nestedDir.copyRecursively(tempPromote, overwrite = true)
        targetDir.deleteRecursively()
        tempPromote.renameTo(targetDir)
    }

    private fun copyDocumentTreeRecursively(
        resolver: ContentResolver,
        treeUri: Uri,
        documentId: String,
        targetDir: File,
        depth: Int,
        onFileCopied: (String) -> Unit
    ) {
        if (downloadCancelled) {
            throw CancellationException("تم إلغاء الاستيراد.")
        }
        if (depth > MAX_TREE_DEPTH) return

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

            while (cursor.moveToNext()) {
                if (downloadCancelled) throw CancellationException("تم إلغاء الاستيراد.")
                val childId = cursor.getString(idIdx) ?: continue
                val childName = cursor.getString(nameIdx) ?: continue
                val mimeType = cursor.getString(mimeIdx) ?: ""

                // Prevent path traversal from malicious document providers
                val safeName = childName.replace("/", "_").replace("\\", "_")
                if (safeName == "." || safeName == "..") continue

                val childDest = File(targetDir, safeName)
                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    childDest.mkdirs()
                    copyDocumentTreeRecursively(
                        resolver = resolver,
                        treeUri = treeUri,
                        documentId = childId,
                        targetDir = childDest,
                        depth = depth + 1,
                        onFileCopied = onFileCopied
                    )
                } else {
                    val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    resolver.openInputStream(fileUri)?.use { input ->
                        FileOutputStream(childDest).use { output ->
                            input.copyTo(output)
                        }
                    }
                    onFileCopied(safeName)
                }
            }
        }
    }

    companion object {
        private const val TAG = "VoskModelManager"
        private const val MAX_TREE_DEPTH = 4
        const val RELATIVE_ARABIC_MODEL_PATH = "vosk_models/ar"

        fun isValidModelDirectory(dir: File): Boolean {
            if (!dir.exists() || !dir.isDirectory) return false
            val hasAcousticModel = File(dir, "am/final.mdl").isFile || File(dir, "final.mdl").isFile
            val hasConfig = File(dir, "conf/mfcc.conf").isFile ||
                File(dir, "conf/model.conf").isFile ||
                File(dir, "mfcc.conf").isFile
            val hasGraphOrFst = File(dir, "graph").isDirectory ||
                File(dir, "HCLG.fst").isFile ||
                File(dir, "Gr.fst").isFile
            return hasAcousticModel && hasConfig && hasGraphOrFst
        }

        fun resolveActualModelRoot(rootDir: File): File? {
            if (!rootDir.exists() || !rootDir.isDirectory) return null
            if (isValidModelDirectory(rootDir)) return rootDir

            val firstLevel = rootDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
            for (child in firstLevel) {
                if (isValidModelDirectory(child)) return child
            }
            for (child in firstLevel) {
                val secondLevel = child.listFiles()?.filter { it.isDirectory } ?: emptyList()
                for (grandChild in secondLevel) {
                    if (isValidModelDirectory(grandChild)) return grandChild
                }
            }
            return null
        }

        fun extractZipSafely(
            inputStream: InputStream,
            targetDir: File,
            isCancelled: () -> Boolean = { false }
        ) {
            targetDir.mkdirs()
            val canonicalTarget = targetDir.canonicalPath
            ZipInputStream(inputStream).use { zis ->
                val buffer = ByteArray(8192)
                var entry = zis.nextEntry
                while (entry != null) {
                    if (isCancelled()) {
                        throw CancellationException("تم إلغاء فك الضغط.")
                    }
                    val outFile = File(targetDir, entry.name)
                    val canonicalOut = outFile.canonicalPath
                    if (!canonicalOut.startsWith(canonicalTarget + File.separator) &&
                        canonicalOut != canonicalTarget
                    ) {
                        throw SecurityException("Zip entry escapes target directory: ${entry.name}")
                    }

                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                fos.write(buffer, 0, read)
                            }
                            fos.flush()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        fun calculateDirectorySizeMb(dir: File): Long {
            if (!dir.exists()) return 0L
            val bytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            return bytes / (1024L * 1024L)
        }
    }
}
