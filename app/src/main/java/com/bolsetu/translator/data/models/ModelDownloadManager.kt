package com.bolsetu.translator.data.models

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed class PackDownloadState {
    data object Idle : PackDownloadState()
    data class Downloading(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val currentFileName: String,
        val speedBytesPerSec: Long
    ) : PackDownloadState() {
        val progress: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data object Installed : PackDownloadState()
    data class Error(val message: String) : PackDownloadState()
}

/**
 * Handles resumable HTTP downloads from Hugging Face and local SAF file/folder imports
 * so model packs can be installed over Wi-Fi or imported offline from phone storage.
 */
class ModelDownloadManager(
    private val context: Context,
    private val storageManager: ModelStorageManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<ModelPackId, Job>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _states = MutableStateFlow<Map<ModelPackId, PackDownloadState>>(emptyMap())
    val states: StateFlow<Map<ModelPackId, PackDownloadState>> = _states.asStateFlow()

    init {
        refreshInstalledStates()
    }

    fun refreshInstalledStates() {
        val map = ModelPackId.entries.associateWith { id ->
            val current = _states.value[id]
            if (current is PackDownloadState.Downloading) {
                current
            } else if (storageManager.isPackInstalled(id)) {
                PackDownloadState.Installed
            } else {
                PackDownloadState.Idle
            }
        }
        _states.value = map
    }

    fun startDownload(packId: ModelPackId) {
        if (activeJobs[packId]?.isActive == true) return
        val spec = ModelCatalog.byId(packId)
        if (spec.files.isEmpty()) return

        val job = scope.launch {
            val targetDir = storageManager.packDir(packId).apply { mkdirs() }
            val totalPackBytes = spec.totalBytes
            var completedPackBytes = 0L

            try {
                for (fileSpec in spec.files) {
                    val finalFile = File(targetDir, fileSpec.fileName)
                    if (finalFile.exists() && finalFile.length() == fileSpec.expectedBytes) {
                        completedPackBytes += finalFile.length()
                        continue
                    }

                    val partFile = File(targetDir, "${fileSpec.fileName}.part")
                    val existingBytes = if (partFile.exists()) partFile.length() else 0L

                    val requestBuilder = Request.Builder()
                        .url(fileSpec.downloadUrl)
                        .header("User-Agent", "BolSetu-Android/1.0")
                    if (existingBytes > 0L) {
                        requestBuilder.header("Range", "bytes=$existingBytes-")
                    }

                    client.newCall(requestBuilder.build()).execute().use { response ->
                        val isResumed = response.code == 206
                        if (!response.isSuccessful && response.code != 416) {
                            throw IllegalStateException("HTTP ${response.code} for ${fileSpec.fileName}")
                        }
                        if (response.code == 416 && existingBytes >= fileSpec.expectedBytes) {
                            partFile.renameTo(finalFile)
                            completedPackBytes += finalFile.length()
                            return@use
                        }

                        val body = response.body ?: throw IllegalStateException("Empty response body")
                        val offset = if (isResumed) existingBytes else 0L
                        val fileTotal = if (isResumed) {
                            offset + body.contentLength().coerceAtLeast(0L)
                        } else {
                            body.contentLength().takeIf { it > 0L } ?: fileSpec.expectedBytes
                        }

                        var fileWritten = offset
                        var lastUiUpdate = System.currentTimeMillis()
                        var bytesSinceTick = 0L
                        var lastSpeed = 0L

                        FileOutputStream(partFile, isResumed).use { fos ->
                            val buf = ByteArray(64 * 1024)
                            val stream = body.byteStream()
                            while (true) {
                                val read = stream.read(buf)
                                if (read == -1) break
                                fos.write(buf, 0, read)
                                fileWritten += read
                                bytesSinceTick += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastUiUpdate
                                if (elapsed >= 250L) {
                                    lastSpeed = (bytesSinceTick * 1000L) / elapsed.coerceAtLeast(1L)
                                    bytesSinceTick = 0L
                                    lastUiUpdate = now
                                    updateState(
                                        packId,
                                        PackDownloadState.Downloading(
                                            downloadedBytes = (completedPackBytes + fileWritten).coerceAtMost(totalPackBytes),
                                            totalBytes = maxOf(totalPackBytes, completedPackBytes + fileTotal),
                                            currentFileName = fileSpec.fileName,
                                            speedBytesPerSec = lastSpeed
                                        )
                                    )
                                }
                            }
                        }
                        if (!partFile.renameTo(finalFile)) {
                            partFile.copyTo(finalFile, overwrite = true)
                            partFile.delete()
                        }
                        completedPackBytes += finalFile.length()
                    }
                }
                updateState(packId, PackDownloadState.Installed)
            } catch (ce: CancellationException) {
                updateState(
                    packId,
                    if (storageManager.isPackInstalled(packId)) PackDownloadState.Installed else PackDownloadState.Idle
                )
            } catch (t: Throwable) {
                updateState(
                    packId,
                    PackDownloadState.Error(t.message ?: "Download failed")
                )
            } finally {
                activeJobs.remove(packId)
            }
        }
        activeJobs[packId] = job
    }

    fun cancelDownload(packId: ModelPackId) {
        activeJobs.remove(packId)?.cancel()
        refreshInstalledStates()
    }

    fun deletePack(packId: ModelPackId) {
        activeJobs.remove(packId)?.cancel()
        storageManager.deletePack(packId)
        refreshInstalledStates()
    }

    fun importLocalGguf(uri: Uri, onComplete: (Result<String>) -> Unit) {
        scope.launch {
            try {
                val doc = DocumentFile.fromSingleUri(context, uri)
                val name = doc?.name ?: "custom.gguf"
                if (!name.endsWith(".gguf", ignoreCase = true)) {
                    onComplete(Result.failure(IllegalArgumentException("Please select a .gguf model file.")))
                    return@launch
                }
                val dir = storageManager.packDir(ModelPackId.CUSTOM_LOCAL_GGUF).apply { mkdirs() }
                val dest = File(dir, "model.gguf")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                } ?: throw IllegalStateException("Unable to read selected file.")
                refreshInstalledStates()
                onComplete(Result.success(name))
            } catch (t: Throwable) {
                onComplete(Result.failure(t))
            }
        }
    }

    fun importLocalOnnxFolder(treeUri: Uri, packId: ModelPackId, onComplete: (Result<Unit>) -> Unit) {
        scope.launch {
            try {
                val root = DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw IllegalStateException("Unable to open selected folder.")
                val spec = ModelCatalog.byId(packId)
                val destDir = storageManager.packDir(packId).apply { mkdirs() }
                val availableFiles = collectFilesRecursively(root)

                for (required in spec.files) {
                    val match = availableFiles[required.fileName]
                        ?: throw IllegalStateException("Missing ${required.fileName} inside selected folder.")
                    val destFile = File(destDir, required.fileName)
                    context.contentResolver.openInputStream(match.uri)?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    } ?: throw IllegalStateException("Could not read ${required.fileName}")
                }
                refreshInstalledStates()
                onComplete(Result.success(Unit))
            } catch (t: Throwable) {
                onComplete(Result.failure(t))
            }
        }
    }

    private fun collectFilesRecursively(dir: DocumentFile): Map<String, DocumentFile> {
        val result = HashMap<String, DocumentFile>()
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                result.putAll(collectFilesRecursively(child))
            } else if (child.isFile && child.name != null) {
                result[child.name!!] = child
            }
        }
        return result
    }

    private fun updateState(packId: ModelPackId, state: PackDownloadState) {
        _states.update { it + (packId to state) }
    }
}
