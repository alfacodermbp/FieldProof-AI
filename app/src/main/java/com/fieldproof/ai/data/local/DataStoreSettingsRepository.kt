package com.fieldproof.ai.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.fieldproof.ai.domain.model.AppLanguageMode
import com.fieldproof.ai.domain.model.AppSettings
import com.fieldproof.ai.domain.model.AppThemeMode
import com.fieldproof.ai.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.fieldProofDataStore: DataStore<Preferences> by preferencesDataStore(name = "fieldproof_settings")

class DataStoreSettingsRepository(
    private val context: Context,
    private val db: FieldProofDatabase,
    private val storage: PrivateEvidenceStorage
) : SettingsRepository {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language_mode")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val OFFLINE_ONLY = booleanPreferencesKey("offline_only")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
    }

    override val settings: Flow<AppSettings> = context.fieldProofDataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            AppSettings(
                theme = prefs[Keys.THEME]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() } ?: AppThemeMode.DARK,
                language = prefs[Keys.LANGUAGE]?.let { runCatching { AppLanguageMode.valueOf(it) }.getOrNull() } ?: AppLanguageMode.ENGLISH,
                reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
                offlineOnly = prefs[Keys.OFFLINE_ONLY] ?: true,
                onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
                selectedModelId = prefs[Keys.SELECTED_MODEL_ID] ?: "qwen3-0.6b-int4"
            )
        }

    override suspend fun setTheme(theme: AppThemeMode) {
        context.fieldProofDataStore.edit { it[Keys.THEME] = theme.name }
    }

    override suspend fun setLanguage(language: AppLanguageMode) {
        context.fieldProofDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    override suspend fun setReducedMotion(enabled: Boolean) {
        context.fieldProofDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    override suspend fun setOfflineOnly(enabled: Boolean) {
        context.fieldProofDataStore.edit { it[Keys.OFFLINE_ONLY] = enabled }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        context.fieldProofDataStore.edit { it[Keys.ONBOARDING_DONE] = completed }
    }

    override suspend fun setSelectedModelId(modelId: String) {
        context.fieldProofDataStore.edit { it[Keys.SELECTED_MODEL_ID] = modelId }
    }

    override suspend fun clearAllLocalData() = withContext(Dispatchers.IO) {
        db.clearAllTables()
        storage.deleteAllUserData()
    }
}
