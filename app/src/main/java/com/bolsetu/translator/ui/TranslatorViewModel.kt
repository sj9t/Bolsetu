package com.bolsetu.translator.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bolsetu.translator.BolSetuApp
import com.bolsetu.translator.ai.pipeline.LanguageDetector
import com.bolsetu.translator.ai.pipeline.NoOfflineModelInstalledException
import com.bolsetu.translator.data.local.UserPreferences
import com.bolsetu.translator.data.models.DeviceResourceSnapshot
import com.bolsetu.translator.data.models.ModelPackId
import com.bolsetu.translator.data.models.PackDownloadState
import com.bolsetu.translator.domain.model.AppThemeMode
import com.bolsetu.translator.domain.model.DetectedLanguage
import com.bolsetu.translator.domain.model.EnginePreference
import com.bolsetu.translator.domain.model.TranslationAction
import com.bolsetu.translator.domain.model.TranslationHistoryItem
import com.bolsetu.translator.domain.model.TranslationProgress
import com.bolsetu.translator.domain.model.TranslationResult
import com.bolsetu.translator.domain.model.TranslationStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TranslatorUiState(
    val inputText: String = "",
    val detectedLanguage: DetectedLanguage = DetectedLanguage.UNKNOWN,
    val selectedStyle: TranslationStyle = TranslationStyle.NATURAL,
    val isTranslating: Boolean = false,
    val progress: TranslationProgress? = null,
    val result: TranslationResult? = null,
    val errorMessage: String? = null,
    val needsModelSetup: Boolean = false,
    val bannerMessage: String? = null
)

class TranslatorViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BolSetuApp
    private val storageManager = app.storageManager
    private val downloadManager = app.downloadManager
    private val prefsRepo = app.preferencesRepository
    private val repo = app.translatorRepository
    private val orchestrator = app.orchestrator

    private val _uiState = MutableStateFlow(TranslatorUiState())
    val uiState: StateFlow<TranslatorUiState> = _uiState.asStateFlow()

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val history: StateFlow<List<TranslationHistoryItem>> = repo.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cacheCount: StateFlow<Int> = repo.observeCacheCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val downloadStates: StateFlow<Map<ModelPackId, PackDownloadState>> = downloadManager.states

    private val _deviceSnapshot = MutableStateFlow(storageManager.getDeviceSnapshot())
    val deviceSnapshot: StateFlow<DeviceResourceSnapshot> = _deviceSnapshot.asStateFlow()

    private var activeTranslationJob: Job? = null
    private var styleInitialized = false

    init {
        viewModelScope.launch {
            prefsRepo.preferences.collect { p ->
                if (!styleInitialized) {
                    styleInitialized = true
                    _uiState.update { it.copy(selectedStyle = p.defaultStyle) }
                }
            }
        }
        viewModelScope.launch {
            downloadManager.states.collect {
                _deviceSnapshot.value = storageManager.getDeviceSnapshot()
                val anyInstalled = storageManager.isPackInstalled(ModelPackId.QUIETCHIP_HINGLISH_ONNX) ||
                    storageManager.isPackInstalled(ModelPackId.NLLB_HINDI_ONNX) ||
                    storageManager.getActiveGgufFile() != null
                if (anyInstalled) {
                    _uiState.update { it.copy(needsModelSetup = false) }
                }
            }
        }
    }

    fun onInputChanged(newText: String) {
        val detected = if (newText.isBlank()) {
            DetectedLanguage.UNKNOWN
        } else {
            LanguageDetector.detect(newText).language
        }
        _uiState.update {
            it.copy(
                inputText = newText,
                detectedLanguage = detected,
                errorMessage = null
            )
        }
    }

    fun onStyleSelected(style: TranslationStyle) {
        _uiState.update { it.copy(selectedStyle = style) }
        val currentInput = _uiState.value.inputText
        if (currentInput.isNotBlank() && _uiState.value.result != null) {
            runTranslation(TranslationAction.TRANSLATE)
        }
    }

    fun clearInput() {
        _uiState.update {
            it.copy(
                inputText = "",
                detectedLanguage = DetectedLanguage.UNKNOWN,
                result = null,
                errorMessage = null
            )
        }
    }

    fun swapOutputToInput() {
        val out = _uiState.value.result?.primaryTranslation ?: return
        onInputChanged(out)
        _uiState.update { it.copy(result = null) }
    }

    fun loadFromHistory(item: TranslationHistoryItem) {
        _uiState.update {
            it.copy(
                inputText = item.sourceText,
                detectedLanguage = item.detectedLanguage,
                selectedStyle = item.style,
                result = TranslationResult(
                    sourceText = item.sourceText,
                    primaryTranslation = item.translatedText,
                    alternatives = item.alternatives,
                    detectedLanguage = item.detectedLanguage,
                    style = item.style,
                    engineUsed = item.engineUsed,
                    latencyMs = item.latencyMs,
                    fromCache = true
                ),
                errorMessage = null
            )
        }
    }

    fun runTranslation(action: TranslationAction = TranslationAction.TRANSLATE) {
        val text = _uiState.value.inputText.trim()
        if (text.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Enter Hindi or Hinglish text to translate.") }
            return
        }

        activeTranslationJob?.cancel()
        orchestrator.cancelCurrent()

        activeTranslationJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTranslating = true,
                    progress = TranslationProgress("Preparing offline engine…", 0.05f),
                    errorMessage = null,
                    needsModelSetup = false
                )
            }

            try {
                val res = orchestrator.translate(
                    rawInput = text,
                    style = _uiState.value.selectedStyle,
                    action = action,
                    currentEnglishOutput = _uiState.value.result?.primaryTranslation,
                    prefs = preferences.value,
                    onProgress = { progress ->
                        _uiState.update { state -> state.copy(progress = progress) }
                    }
                )
                _uiState.update {
                    it.copy(
                        isTranslating = false,
                        progress = null,
                        result = res,
                        detectedLanguage = res.detectedLanguage
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isTranslating = false,
                        progress = null
                    )
                }
            } catch (e: NoOfflineModelInstalledException) {
                _uiState.update {
                    it.copy(
                        isTranslating = false,
                        progress = null,
                        needsModelSetup = true,
                        errorMessage = e.message
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isTranslating = false,
                        progress = null,
                        errorMessage = t.message ?: "Translation failed."
                    )
                }
            }
        }
    }

    fun cancelTranslation() {
        orchestrator.cancelCurrent()
        activeTranslationJob?.cancel()
        _uiState.update { it.copy(isTranslating = false, progress = null) }
    }

    fun promoteAlternative(alternative: String) {
        val current = _uiState.value.result ?: return
        val newAlts = (listOf(current.primaryTranslation) + current.alternatives)
            .filter { !it.equals(alternative, ignoreCase = true) }
            .distinct()
        _uiState.update {
            it.copy(
                result = current.copy(
                    primaryTranslation = alternative,
                    alternatives = newAlts
                )
            )
        }
    }

    fun toggleFavorite(item: TranslationHistoryItem) {
        viewModelScope.launch {
            repo.setFavorite(item.id, !item.isFavorite)
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            repo.deleteHistoryItem(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repo.clearHistory()
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            orchestrator.clearMemoryCache()
            repo.clearCache()
            _uiState.update { it.copy(bannerMessage = "Translation cache cleared.") }
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun startPackDownload(packId: ModelPackId) = downloadManager.startDownload(packId)
    fun cancelPackDownload(packId: ModelPackId) = downloadManager.cancelDownload(packId)

    fun deletePack(packId: ModelPackId) {
        viewModelScope.launch {
            orchestrator.releaseAllModels()
            downloadManager.deletePack(packId)
            _deviceSnapshot.value = storageManager.getDeviceSnapshot()
        }
    }

    fun importLocalGguf(uri: Uri) {
        downloadManager.importLocalGguf(uri) { result ->
            result.onSuccess { fileName ->
                _uiState.update { it.copy(bannerMessage = "Imported $fileName for offline use.") }
                _deviceSnapshot.value = storageManager.getDeviceSnapshot()
            }.onFailure { err ->
                _uiState.update { it.copy(bannerMessage = err.message ?: "Import failed.") }
            }
        }
    }

    fun importLocalOnnxFolder(uri: Uri, packId: ModelPackId) {
        downloadManager.importLocalOnnxFolder(uri, packId) { result ->
            result.onSuccess {
                _uiState.update { it.copy(bannerMessage = "Imported ONNX model folder.") }
                _deviceSnapshot.value = storageManager.getDeviceSnapshot()
            }.onFailure { err ->
                _uiState.update { it.copy(bannerMessage = err.message ?: "Folder import failed.") }
            }
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setDefaultStyle(style: TranslationStyle) {
        viewModelScope.launch { prefsRepo.setDefaultStyle(style) }
    }

    fun setEnginePreference(pref: EnginePreference) {
        viewModelScope.launch { prefsRepo.setEnginePreference(pref) }
    }

    fun setUseNnapi(enabled: Boolean) {
        viewModelScope.launch {
            orchestrator.releaseOnnxModels()
            prefsRepo.setUseNnapiAcceleration(enabled)
        }
    }

    fun setLowRamMode(enabled: Boolean) {
        viewModelScope.launch {
            orchestrator.releaseAllModels()
            prefsRepo.setLowRamMode(enabled)
        }
    }

    fun setCacheEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setCacheEnabled(enabled) }
    }

    fun hasAnyModelInstalled(): Boolean {
        return storageManager.isPackInstalled(ModelPackId.QUIETCHIP_HINGLISH_ONNX) ||
            storageManager.isPackInstalled(ModelPackId.NLLB_HINDI_ONNX) ||
            storageManager.getActiveGgufFile() != null
    }

    fun refreshSnapshot() {
        downloadManager.refreshInstalledStates()
        _deviceSnapshot.value = storageManager.getDeviceSnapshot()
    }
}
