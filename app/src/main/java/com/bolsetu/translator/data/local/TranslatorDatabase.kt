package com.bolsetu.translator.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.bolsetu.translator.domain.model.DetectedLanguage
import com.bolsetu.translator.domain.model.TranslationHistoryItem
import com.bolsetu.translator.domain.model.TranslationStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "translation_history")
data class TranslationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceText: String,
    val translatedText: String,
    val alternativesJson: String,
    val detectedLanguage: String,
    val style: String,
    val engineUsed: String,
    val isFavorite: Boolean = false,
    val latencyMs: Long = 0L,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "translation_cache")
data class TranslationCacheEntity(
    @PrimaryKey val cacheKey: String,
    val sourceText: String,
    val translatedText: String,
    val alternativesJson: String,
    val detectedLanguage: String,
    val style: String,
    val engineUsed: String,
    val hitCount: Int = 1,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface TranslatorDao {

    @Query("SELECT * FROM translation_history ORDER BY timestamp DESC LIMIT 200")
    fun observeHistory(): Flow<List<TranslationHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entity: TranslationHistoryEntity): Long

    @Query("UPDATE translation_history SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("DELETE FROM translation_history WHERE id = :id")
    suspend fun deleteHistoryItem(id: Long)

    @Query("DELETE FROM translation_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM translation_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun getCached(key: String): TranslationCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCache(entity: TranslationCacheEntity)

    @Query("UPDATE translation_cache SET hitCount = hitCount + 1, updatedAt = :now WHERE cacheKey = :key")
    suspend fun touchCache(key: String, now: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM translation_cache")
    fun observeCacheCount(): Flow<Int>

    @Query("DELETE FROM translation_cache")
    suspend fun clearCache()
}

@Database(
    entities = [TranslationHistoryEntity::class, TranslationCacheEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TranslatorDatabase : RoomDatabase() {
    abstract fun dao(): TranslatorDao

    companion object {
        @Volatile
        private var INSTANCE: TranslatorDatabase? = null

        fun getInstance(context: Context): TranslatorDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TranslatorDatabase::class.java,
                    "bolsetu_translator.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class LocalTranslatorRepository(private val dao: TranslatorDao) {

    fun observeHistory(): Flow<List<TranslationHistoryItem>> =
        dao.observeHistory().map { list ->
            list.map { e ->
                val alts = runCatching { Json.decodeFromString<List<String>>(e.alternativesJson) }
                    .getOrDefault(emptyList())
                TranslationHistoryItem(
                    id = e.id,
                    sourceText = e.sourceText,
                    translatedText = e.translatedText,
                    alternatives = alts,
                    detectedLanguage = runCatching { DetectedLanguage.valueOf(e.detectedLanguage) }
                        .getOrDefault(DetectedLanguage.HINGLISH),
                    style = runCatching { TranslationStyle.valueOf(e.style) }
                        .getOrDefault(TranslationStyle.NATURAL),
                    engineUsed = e.engineUsed,
                    isFavorite = e.isFavorite,
                    latencyMs = e.latencyMs,
                    timestamp = e.timestamp
                )
            }
        }

    fun observeCacheCount(): Flow<Int> = dao.observeCacheCount()

    suspend fun saveHistory(
        sourceText: String,
        translatedText: String,
        alternatives: List<String>,
        detectedLanguage: DetectedLanguage,
        style: TranslationStyle,
        engineUsed: String,
        latencyMs: Long
    ) {
        dao.insertHistory(
            TranslationHistoryEntity(
                sourceText = sourceText,
                translatedText = translatedText,
                alternativesJson = Json.encodeToString(alternatives),
                detectedLanguage = detectedLanguage.name,
                style = style.name,
                engineUsed = engineUsed,
                latencyMs = latencyMs
            )
        )
    }

    suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)
    suspend fun deleteHistoryItem(id: Long) = dao.deleteHistoryItem(id)
    suspend fun clearHistory() = dao.clearHistory()

    suspend fun getCached(key: String): TranslationCacheEntity? {
        val hit = dao.getCached(key)
        if (hit != null) dao.touchCache(key)
        return hit
    }

    suspend fun putCache(
        key: String,
        sourceText: String,
        translatedText: String,
        alternatives: List<String>,
        detectedLanguage: DetectedLanguage,
        style: TranslationStyle,
        engineUsed: String
    ) {
        dao.upsertCache(
            TranslationCacheEntity(
                cacheKey = key,
                sourceText = sourceText,
                translatedText = translatedText,
                alternativesJson = Json.encodeToString(alternatives),
                detectedLanguage = detectedLanguage.name,
                style = style.name,
                engineUsed = engineUsed
            )
        )
    }

    suspend fun clearCache() = dao.clearCache()
}
