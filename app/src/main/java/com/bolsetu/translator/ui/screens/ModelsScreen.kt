package com.bolsetu.translator.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolsetu.translator.data.models.DeviceResourceSnapshot
import com.bolsetu.translator.data.models.ModelCatalog
import com.bolsetu.translator.data.models.ModelEngineType
import com.bolsetu.translator.data.models.ModelPackId
import com.bolsetu.translator.data.models.ModelPackSpec
import com.bolsetu.translator.data.models.ModelStorageManager
import com.bolsetu.translator.data.models.PackDownloadState

@Composable
fun ModelsScreen(
    downloadStates: Map<ModelPackId, PackDownloadState>,
    deviceSnapshot: DeviceResourceSnapshot,
    cacheCount: Int,
    onDownload: (ModelPackId) -> Unit,
    onCancelDownload: (ModelPackId) -> Unit,
    onDeletePack: (ModelPackId) -> Unit,
    onImportGguf: (Uri) -> Unit,
    onImportOnnxFolder: (Uri, ModelPackId) -> Unit,
    onClearCache: () -> Unit
) {
    var pendingFolderPack by remember { mutableStateOf<ModelPackId?>(null) }

    val ggufPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportGguf(uri)
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val pack = pendingFolderPack
        pendingFolderPack = null
        if (uri != null && pack != null) {
            onImportOnnxFolder(uri, pack)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DeviceResourceCard(
                snapshot = deviceSnapshot,
                cacheCount = cacheCount,
                onClearCache = onClearCache
            )
        }

        items(ModelCatalog.packs, key = { it.id.name }) { spec ->
            val state = downloadStates[spec.id] ?: PackDownloadState.Idle
            ModelPackCard(
                spec = spec,
                state = state,
                onDownload = { onDownload(spec.id) },
                onCancel = { onCancelDownload(spec.id) },
                onDelete = { onDeletePack(spec.id) },
                onImportGguf = { ggufPicker.launch(arrayOf("*/*")) },
                onImportFolder = {
                    pendingFolderPack = spec.id
                    folderPicker.launch(null)
                }
            )
        }
    }
}

@Composable
private fun DeviceResourceCard(
    snapshot: DeviceResourceSnapshot,
    cacheCount: Int,
    onClearCache: () -> Unit
) {
    OutlinedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Device Storage & Memory",
                style = MaterialTheme.typography.titleMedium
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "RAM: ${ModelStorageManager.formatBytes(snapshot.availableRamBytes)} free / ${ModelStorageManager.formatBytes(snapshot.totalRamBytes)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Storage: ${ModelStorageManager.formatBytes(snapshot.freeStorageBytes)} free • Models: ${ModelStorageManager.formatBytes(snapshot.totalModelsBytes)}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cached translations: $cacheCount",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onClearCache,
                    enabled = cacheCount > 0
                ) {
                    Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear Cache")
                }
            }
        }
    }
}

@Composable
private fun ModelPackCard(
    spec: ModelPackSpec,
    state: PackDownloadState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onImportGguf: () -> Unit,
    onImportFolder: () -> Unit
) {
    ElevatedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = spec.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = spec.subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (state is PackDownloadState.Installed) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Installed",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                } else if (spec.isRecommendedDefault) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "Recommended",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = spec.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "Est. RAM: ~${spec.estimatedRamMb} MB • Source: ${spec.sourceRepo}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (state) {
                is PackDownloadState.Downloading -> {
                    val dlText = ModelStorageManager.formatBytes(state.downloadedBytes)
                    val totText = ModelStorageManager.formatBytes(state.totalBytes)
                    val spdText = ModelStorageManager.formatBytes(state.speedBytesPerSec) + "/s"
                    Text(
                        text = "${state.currentFileName}: $dlText / $totText ($spdText)",
                        style = MaterialTheme.typography.labelMedium
                    )
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    }
                }

                is PackDownloadState.Error -> {
                    Text(
                        text = "Error: ${state.message}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onDownload) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry Download")
                        }
                    }
                }

                is PackDownloadState.Installed -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(onClick = onDelete) {
                            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remove")
                        }
                    }
                }

                is PackDownloadState.Idle -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (spec.id == ModelPackId.CUSTOM_LOCAL_GGUF) {
                            Button(onClick = onImportGguf) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import .gguf File")
                            }
                        } else {
                            Button(onClick = onDownload) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download")
                            }
                            if (spec.engineType != ModelEngineType.GGUF_REFINER) {
                                OutlinedButton(onClick = onImportFolder) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Import Folder")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
