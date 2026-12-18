package com.bolsetu.translator.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bolsetu.translator.data.local.UserPreferences
import com.bolsetu.translator.domain.model.AppThemeMode
import com.bolsetu.translator.domain.model.EnginePreference
import com.bolsetu.translator.domain.model.TranslationStyle

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    onThemeChanged: (AppThemeMode) -> Unit,
    onDefaultStyleChanged: (TranslationStyle) -> Unit,
    onEngineChanged: (EnginePreference) -> Unit,
    onNnapiChanged: (Boolean) -> Unit,
    onLowRamChanged: (Boolean) -> Unit,
    onCacheChanged: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Appearance
        ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onThemeChanged(mode) },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
            }
        }

        // Default Translation Style
        ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Default Translation Style", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TranslationStyle.entries.forEach { style ->
                        FilterChip(
                            selected = preferences.defaultStyle == style,
                            onClick = { onDefaultStyleChanged(style) },
                            label = { Text(style.displayName) }
                        )
                    }
                }
            }
        }

        // Offline AI Engine Routing
        ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Offline AI Engine Mode", style = MaterialTheme.typography.titleMedium)
                EnginePreference.entries.forEach { pref ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEngineChanged(pref) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = preferences.enginePreference == pref,
                            onClick = { onEngineChanged(pref) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pref.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(pref.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Performance & Memory
        ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Performance & Memory (6 GB–8 GB RAM)", style = MaterialTheme.typography.titleMedium)

                SwitchRow(
                    title = "Hardware Acceleration (NNAPI)",
                    subtitle = "Use Android NPU/GPU delegate when supported; falls back safely to CPU",
                    checked = preferences.useNnapiAcceleration,
                    onCheckedChange = onNnapiChanged
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchRow(
                    title = "Low-RAM Mode",
                    subtitle = "Unloads inactive models immediately and caps threads to reduce peak RAM",
                    checked = preferences.lowRamMode,
                    onCheckedChange = onLowRamChanged
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchRow(
                    title = "Cache Frequent Translations",
                    subtitle = "Instant 0 ms results for previously translated phrases",
                    checked = preferences.cacheEnabled,
                    onCheckedChange = onCacheChanged
                )
            }
        }

        // Privacy Guarantee
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "100% Private & Offline",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Works in Airplane Mode after model download. Zero telemetry, no cloud translation APIs, no ads, and no account required. All text and history stay on your device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
