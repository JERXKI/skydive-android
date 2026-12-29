package com.skydive.agent.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.skydive.agent.agent.LlmConfig
import com.skydive.agent.agent.LlmProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.skydiveDataStore by preferencesDataStore(name = "skydive_settings")

enum class LanguageMode(
    val displayName: String,
    val sttLocaleTag: String,
    val promptHint: String,
) {
    AUTO_HINGLISH("Auto (EN + Hinglish)", "en-IN", "Match user language (English, Hindi, or Hinglish)."),
    EN_IN("English (India)", "en-IN", "Reply concisely in Indian English."),
    EN_US("English (US)", "en-US", "Reply concisely in English."),
    HI_IN("Hindi (हिन्दी)", "hi-IN", "Reply concisely in Hindi (Devanagari)."),
}

data class AppSettings(
    val provider: LlmProvider = LlmProvider.LOCAL_ONLY,
    val model: String = LlmProvider.GEMINI.defaultModel,
    val baseUrl: String = LlmProvider.GEMINI.defaultBaseUrl,
    val languageMode: LanguageMode = LanguageMode.AUTO_HINGLISH,
    val speakReplies: Boolean = true,
    val confirmEveryUiAction: Boolean = false,
    val continuousVoice: Boolean = false,
    val maxSteps: Int = 8,
    val sessionMinutes: Int = 5,
    val disclosureAccepted: Boolean = false,
    val apiKeyPresent: Boolean = false,
) {
    fun toLlmConfig(apiKey: String): LlmConfig {
        val resolvedBase = baseUrl.ifBlank { provider.defaultBaseUrl }
        val resolvedModel = model.ifBlank { provider.defaultModel }
        return LlmConfig(
            provider = provider,
            apiKey = apiKey,
            model = resolvedModel,
            baseUrl = resolvedBase,
        )
    }
}

class SettingsRepository(
    private val context: Context,
    private val secretStore: KeystoreSecretStore,
) {
    val settingsFlow: Flow<AppSettings> = context.skydiveDataStore.data.map { prefs ->
        val providerName = prefs[KEY_PROVIDER] ?: LlmProvider.LOCAL_ONLY.name
        val provider = runCatching { LlmProvider.valueOf(providerName) }.getOrDefault(LlmProvider.LOCAL_ONLY)
        val langName = prefs[KEY_LANGUAGE] ?: LanguageMode.AUTO_HINGLISH.name
        val languageMode = runCatching { LanguageMode.valueOf(langName) }.getOrDefault(LanguageMode.AUTO_HINGLISH)

        AppSettings(
            provider = provider,
            model = prefs[KEY_MODEL] ?: provider.defaultModel.ifBlank { LlmProvider.GEMINI.defaultModel },
            baseUrl = prefs[KEY_BASE_URL] ?: provider.defaultBaseUrl.ifBlank { LlmProvider.GEMINI.defaultBaseUrl },
            languageMode = languageMode,
            speakReplies = prefs[KEY_SPEAK_REPLIES] ?: true,
            confirmEveryUiAction = prefs[KEY_CONFIRM_ALL] ?: false,
            continuousVoice = prefs[KEY_CONTINUOUS_VOICE] ?: false,
            maxSteps = (prefs[KEY_MAX_STEPS] ?: 8).coerceIn(1, 20),
            sessionMinutes = (prefs[KEY_SESSION_MINUTES] ?: 5).coerceIn(2, 15),
            disclosureAccepted = prefs[KEY_DISCLOSURE_ACCEPTED] ?: false,
            apiKeyPresent = secretStore.readApiKey().isNotBlank(),
        )
    }

    fun readApiKey(): String = secretStore.readApiKey()

    suspend fun saveProviderConfig(
        provider: LlmProvider,
        model: String,
        baseUrl: String,
        apiKey: String?,
    ) {
        if (apiKey != null) {
            secretStore.saveApiKey(apiKey)
        }
        context.skydiveDataStore.edit { prefs ->
            prefs[KEY_PROVIDER] = provider.name
            prefs[KEY_MODEL] = model.trim().ifBlank { provider.defaultModel }
            prefs[KEY_BASE_URL] = baseUrl.trim().ifBlank { provider.defaultBaseUrl }
        }
    }

    suspend fun saveLanguageMode(mode: LanguageMode) {
        context.skydiveDataStore.edit { prefs -> prefs[KEY_LANGUAGE] = mode.name }
    }

    suspend fun saveSpeakReplies(enabled: Boolean) {
        context.skydiveDataStore.edit { prefs -> prefs[KEY_SPEAK_REPLIES] = enabled }
    }

    suspend fun saveConfirmEveryUiAction(enabled: Boolean) {
        context.skydiveDataStore.edit { prefs -> prefs[KEY_CONFIRM_ALL] = enabled }
    }

    suspend fun saveContinuousVoice(enabled: Boolean) {
        context.skydiveDataStore.edit { prefs -> prefs[KEY_CONTINUOUS_VOICE] = enabled }
    }

    suspend fun saveMaxSteps(steps: Int) {
        context.skydiveDataStore.edit { prefs -> prefs[KEY_MAX_STEPS] = steps.coerceIn(1, 20) }
    }

    suspend fun saveSessionMinutes(minutes: Int) {
        context.skydiveDataStore.edit { prefs -> prefs[KEY_SESSION_MINUTES] = minutes.coerceIn(2, 15) }
    }

    suspend fun setDisclosureAccepted(accepted: Boolean) {
        context.skydiveDataStore.edit { prefs -> prefs[KEY_DISCLOSURE_ACCEPTED] = accepted }
    }

    companion object {
        private val KEY_PROVIDER = stringPreferencesKey("provider")
        private val KEY_MODEL = stringPreferencesKey("model")
        private val KEY_BASE_URL = stringPreferencesKey("base_url")
        private val KEY_LANGUAGE = stringPreferencesKey("language_mode")
        private val KEY_SPEAK_REPLIES = booleanPreferencesKey("speak_replies")
        private val KEY_CONFIRM_ALL = booleanPreferencesKey("confirm_all_ui")
        private val KEY_CONTINUOUS_VOICE = booleanPreferencesKey("continuous_voice")
        private val KEY_MAX_STEPS = intPreferencesKey("max_steps")
        private val KEY_SESSION_MINUTES = intPreferencesKey("session_minutes")
        private val KEY_DISCLOSURE_ACCEPTED = booleanPreferencesKey("disclosure_accepted")
    }
}
