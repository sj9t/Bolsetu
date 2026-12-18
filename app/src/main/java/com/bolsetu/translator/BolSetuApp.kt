package com.bolsetu.translator

import android.app.Application
import android.content.ComponentCallbacks2
import com.bolsetu.translator.ai.llama.LlamaRefinerEngine
import com.bolsetu.translator.ai.pipeline.HybridTranslationOrchestrator
import com.bolsetu.translator.data.local.LocalTranslatorRepository
import com.bolsetu.translator.data.local.TranslatorDatabase
import com.bolsetu.translator.data.local.UserPreferencesRepository
import com.bolsetu.translator.data.models.ModelDownloadManager
import com.bolsetu.translator.data.models.ModelStorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BolSetuApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var storageManager: ModelStorageManager
        private set
    lateinit var downloadManager: ModelDownloadManager
        private set
    lateinit var preferencesRepository: UserPreferencesRepository
        private set
    lateinit var translatorRepository: LocalTranslatorRepository
        private set
    lateinit var llamaRefinerEngine: LlamaRefinerEngine
        private set
    lateinit var orchestrator: HybridTranslationOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        storageManager = ModelStorageManager(this)
        downloadManager = ModelDownloadManager(this, storageManager)
        preferencesRepository = UserPreferencesRepository(this)
        val db = TranslatorDatabase.getInstance(this)
        translatorRepository = LocalTranslatorRepository(db.dao())
        llamaRefinerEngine = LlamaRefinerEngine(this)
        orchestrator = HybridTranslationOrchestrator(
            context = this,
            storageManager = storageManager,
            repository = translatorRepository,
            llamaEngine = llamaRefinerEngine
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            appScope.launch {
                orchestrator.releaseAllModels()
            }
        }
    }
}
