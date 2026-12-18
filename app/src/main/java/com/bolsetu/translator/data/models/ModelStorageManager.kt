package com.bolsetu.translator.data.models

import android.app.ActivityManager
import android.content.Context
import android.os.StatFs
import java.io.File

data class DeviceResourceSnapshot(
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val freeStorageBytes: Long,
    val totalModelsBytes: Long
) {
    val isLowRamDevice: Boolean get() = totalRamBytes in 1L..(6_500_000_000L)
}

/**
 * Manages on-device model directories, integrity checks, storage accounting,
 * and RAM inspection for 6GB-8GB Android devices.
 */
class ModelStorageManager(private val context: Context) {

    val modelsRootDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    fun packDir(packId: ModelPackId): File =
        File(modelsRootDir, packId.folderName)

    fun isPackInstalled(packId: ModelPackId): Boolean {
        val dir = packDir(packId)
        if (!dir.exists()) return false
        val spec = ModelCatalog.byId(packId)
        if (packId == ModelPackId.CUSTOM_LOCAL_GGUF) {
            return File(dir, "model.gguf").let { it.exists() && it.length() > 1024 * 1024 }
        }
        return spec.files.isNotEmpty() && spec.files.all { fileSpec ->
            val f = File(dir, fileSpec.fileName)
            f.exists() && f.length() > 0L
        }
    }

    fun getPackSizeOnDisk(packId: ModelPackId): Long {
        val dir = packDir(packId)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun deletePack(packId: ModelPackId): Boolean {
        val dir = packDir(packId)
        return if (dir.exists()) dir.deleteRecursively() else true
    }

    fun getActiveGgufFile(): File? {
        val priorityOrder = listOf(
            ModelPackId.HINGLISH_REFINER_06B_GGUF,
            ModelPackId.RLM_HINGLISH_2B_GGUF,
            ModelPackId.CUSTOM_LOCAL_GGUF
        )
        return priorityOrder
            .firstOrNull { isPackInstalled(it) }
            ?.let { File(packDir(it), "model.gguf") }
            ?.takeIf { it.exists() }
    }

    fun getDeviceSnapshot(): DeviceResourceSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val stat = StatFs(context.filesDir.absolutePath)
        val freeBytes = stat.availableBytes
        val totalModelBytes = ModelPackId.entries.sumOf { getPackSizeOnDisk(it) }

        return DeviceResourceSnapshot(
            totalRamBytes = memInfo.totalMem,
            availableRamBytes = memInfo.availMem,
            freeStorageBytes = freeBytes,
            totalModelsBytes = totalModelBytes
        )
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = 1024.0
            val mb = kb * 1024.0
            val gb = mb * 1024.0
            return when {
                bytes >= gb -> String.format("%.2f GB", bytes / gb)
                bytes >= mb -> String.format("%.1f MB", bytes / mb)
                bytes >= kb -> String.format("%.0f KB", bytes / kb)
                else -> "$bytes B"
            }
        }
    }
}
