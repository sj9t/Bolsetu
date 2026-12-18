package com.bolsetu.translator.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bolsetu.translator.domain.model.AppThemeMode
import com.bolsetu.translator.domain.model.EnginePreference
import com.bolsetu.translator.domain.model.TranslationStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "bolsetu_prefs")

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val defaultStyle: TranslationStyle = TranslationStyle.NATURAL,
    val enginePreference: EnginePreference = EnginePreference.AUTO_DUAL,
    val useNnapiAcceleration: Boolean = true,
    val lowRamMode: Boolean = false,
    val cacheEnabled: Boolean = true
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_STYLE = stringPreferencesKey("default_style")
        val ENGINE_PREF = stringPreferencesKey("engine_pref")
        val USE_NNAPI = booleanPreferencesKey("use_nnapi")
        val LOW_RAM_MODE = booleanPreferencesKey("low_ram_mode")
        val CACHE_ENABLED = booleanPreferencesKey("cache_enabled")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { AppThemeMode.valueOf(it) }.getOrNull()
            } ?: AppThemeMode.SYSTEM,
            defaultStyle = prefs[Keys.DEFAULT_STYLE]?.let {
                runCatching { TranslationStyle.valueOf(it) }.getOrNull()
            } ?: TranslationStyle.NATURAL,
            enginePreference = prefs[Keys.ENGINE_PREF]?.let {
                runCatching { EnginePreference.valueOf(it) }.getOrNull()
            } ?: EnginePreference.AUTO_DUAL,
            useNnapiAcceleration = prefs[Keys.USE_NNAPI] ?: true,
            lowRamMode = prefs[Keys.LOW_RAM_MODE] ?: false,
            cacheEnabled = prefs[Keys.CACHE_ENABLED] ?: true
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultStyle(style: TranslationStyle) {
        context.dataStore.edit { it[Keys.DEFAULT_STYLE] = style.name }
    }

    suspend fun setEnginePreference(pref: EnginePreference) {
        context.dataStore.edit { it[Keys.ENGINE_PREF] = pref.name }
    }

    suspend fun setUseNnapiAcceleration(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_NNAPI] = enabled }
    }

    suspend fun setLowRamMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LOW_RAM_MODE] = enabled }
    }

    suspend fun setCacheEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CACHE_ENABLED] = enabled }
    }
}
