package com.bolsetu.translator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bolsetu.translator.domain.model.TranslationAction
import com.bolsetu.translator.ui.TranslatorViewModel
import com.bolsetu.translator.ui.screens.HistoryScreen
import com.bolsetu.translator.ui.screens.ModelsScreen
import com.bolsetu.translator.ui.screens.SettingsScreen
import com.bolsetu.translator.ui.screens.TranslatorScreen
import com.bolsetu.translator.ui.theme.BolSetuTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    TRANSLATE("Translate", Icons.Outlined.Translate),
    HISTORY("History", Icons.Outlined.History),
    MODELS("Models", Icons.Outlined.DownloadForOffline),
    SETTINGS("Settings", Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BolSetuRoot()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BolSetuRoot(vm: TranslatorViewModel = viewModel()) {
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val cacheCount by vm.cacheCount.collectAsStateWithLifecycle()
    val downloadStates by vm.downloadStates.collectAsStateWithLifecycle()
    val snapshot by vm.deviceSnapshot.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AppTab.TRANSLATE) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.bannerMessage) {
        val msg = uiState.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.dismissBanner()
        }
    }

    val hasAnyModel = remember(downloadStates) { vm.hasAnyModelInstalled() }

    BolSetuTheme(themeMode = prefs.themeMode) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (currentTab) {
                                AppTab.TRANSLATE -> "BolSetu"
                                AppTab.HISTORY -> "Translation History"
                                AppTab.MODELS -> "Offline AI Models"
                                AppTab.SETTINGS -> "Settings"
                            }
                        )
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    AppTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = {
                                currentTab = tab
                                if (tab == AppTab.MODELS) vm.refreshSnapshot()
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentTab) {
                    AppTab.TRANSLATE -> TranslatorScreen(
                        state = uiState,
                        hasAnyModel = hasAnyModel,
                        onInputChanged = vm::onInputChanged,
                        onStyleSelected = vm::onStyleSelected,
                        onTranslate = { vm.runTranslation(TranslationAction.TRANSLATE) },
                        onCancel = vm::cancelTranslation,
                        onClear = vm::clearInput,
                        onSwapToInput = vm::swapOutputToInput,
                        onImproveGrammar = { vm.runTranslation(TranslationAction.GRAMMAR_IMPROVE) },
                        onRestructure = { vm.runTranslation(TranslationAction.RESTRUCTURE) },
                        onPromoteAlternative = vm::promoteAlternative,
                        onNavigateToModels = { currentTab = AppTab.MODELS }
                    )

                    AppTab.HISTORY -> HistoryScreen(
                        items = history,
                        onSelect = { item ->
                            vm.loadFromHistory(item)
                            currentTab = AppTab.TRANSLATE
                        },
                        onToggleFavorite = vm::toggleFavorite,
                        onDeleteItem = vm::deleteHistoryItem,
                        onClearAll = vm::clearHistory
                    )

                    AppTab.MODELS -> ModelsScreen(
                        downloadStates = downloadStates,
                        deviceSnapshot = snapshot,
                        cacheCount = cacheCount,
                        onDownload = vm::startPackDownload,
                        onCancelDownload = vm::cancelPackDownload,
                        onDeletePack = vm::deletePack,
                        onImportGguf = vm::importLocalGguf,
                        onImportOnnxFolder = vm::importLocalOnnxFolder,
                        onClearCache = vm::clearCache
                    )

                    AppTab.SETTINGS -> SettingsScreen(
                        preferences = prefs,
                        onThemeChanged = vm::setThemeMode,
                        onDefaultStyleChanged = vm::setDefaultStyle,
                        onEngineChanged = vm::setEnginePreference,
                        onNnapiChanged = vm::setUseNnapi,
                        onLowRamChanged = vm::setLowRamMode,
                        onCacheChanged = vm::setCacheEnabled
                    )
                }
            }
        }
    }
}
