package com.pathsense.ai.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.pathsense.ai.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AccessibilityConfig(
    val voiceGuidanceEnabled: Boolean = true,
    val speechRate: Float = 1.15f,
    val speechPitch: Float = 1.0f,
    val speechVolume: Float = 1.0f,
    val speechLanguageTag: String = "en-US",
    val voiceNavigationHintsEnabled: Boolean = true,
    val preferOfflineSpeech: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val ultraHighContrast: Boolean = false,
    val largeTextBoost: Boolean = false,
    val coordinateWithTalkBack: Boolean = true,
    val confidenceThreshold: Float = 0.35f,
    val alertCooldownSeconds: Int = 4,
    val nearbyRadiusMeters: Int = 500,
    val minSeverity: String = "LOW",
    val useNnapi: Boolean = false,
    val shareAiTelemetry: Boolean = false
)

class SessionPreferences(context: Context) {

    private val securePrefs: SharedPreferences = createSecurePrefs(context)
    private val settingsPrefs: SharedPreferences =
        context.getSharedPreferences("pathsense_settings", Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<AccessibilityConfig> = _config.asStateFlow()

    var accessToken: String?
        get() = securePrefs.getString(KEY_ACCESS_TOKEN, null)
        set(value) {
            securePrefs.edit().putString(KEY_ACCESS_TOKEN, value).apply()
        }

    var userId: String?
        get() = securePrefs.getString(KEY_USER_ID, null)
        set(value) {
            securePrefs.edit().putString(KEY_USER_ID, value).apply()
        }

    var userEmail: String?
        get() = securePrefs.getString(KEY_USER_EMAIL, null)
        set(value) {
            securePrefs.edit().putString(KEY_USER_EMAIL, value).apply()
        }

    var userDisplayName: String?
        get() = securePrefs.getString(KEY_USER_NAME, null)
        set(value) {
            securePrefs.edit().putString(KEY_USER_NAME, value).apply()
        }

    var offlineGuestMode: Boolean
        get() = settingsPrefs.getBoolean(KEY_GUEST_MODE, false)
        set(value) {
            settingsPrefs.edit().putBoolean(KEY_GUEST_MODE, value).apply()
        }

    var serverBaseUrl: String
        get() = normalizeBaseUrl(
            settingsPrefs.getString(KEY_BASE_URL, BuildConfig.DEFAULT_BASE_URL)
                ?: BuildConfig.DEFAULT_BASE_URL
        )
        set(value) {
            settingsPrefs.edit().putString(KEY_BASE_URL, normalizeBaseUrl(value)).apply()
        }

    var importedModelPath: String?
        get() = settingsPrefs.getString(KEY_IMPORTED_MODEL_PATH, null)
        set(value) {
            settingsPrefs.edit().putString(KEY_IMPORTED_MODEL_PATH, value).apply()
        }

    var importedModelLabel: String?
        get() = settingsPrefs.getString(KEY_IMPORTED_MODEL_LABEL, null)
        set(value) {
            settingsPrefs.edit().putString(KEY_IMPORTED_MODEL_LABEL, value).apply()
        }

    fun updateConfig(transform: (AccessibilityConfig) -> AccessibilityConfig) {
        val next = transform(_config.value)
        _config.value = next
        settingsPrefs.edit()
            .putBoolean(KEY_VOICE_ENABLED, next.voiceGuidanceEnabled)
            .putFloat(KEY_SPEECH_RATE, next.speechRate)
            .putFloat(KEY_SPEECH_PITCH, next.speechPitch)
            .putFloat(KEY_SPEECH_VOLUME, next.speechVolume)
            .putString(KEY_SPEECH_LANG, next.speechLanguageTag)
            .putBoolean(KEY_VOICE_NAV_HINTS, next.voiceNavigationHintsEnabled)
            .putBoolean(KEY_PREFER_OFFLINE_STT, next.preferOfflineSpeech)
            .putBoolean(KEY_VIBRATION, next.vibrationEnabled)
            .putBoolean(KEY_ULTRA_CONTRAST, next.ultraHighContrast)
            .putBoolean(KEY_LARGE_TEXT, next.largeTextBoost)
            .putBoolean(KEY_TALKBACK_COORD, next.coordinateWithTalkBack)
            .putFloat(KEY_CONFIDENCE, next.confidenceThreshold)
            .putInt(KEY_COOLDOWN_SEC, next.alertCooldownSeconds)
            .putInt(KEY_NEARBY_RADIUS, next.nearbyRadiusMeters)
            .putString(KEY_MIN_SEVERITY, next.minSeverity)
            .putBoolean(KEY_USE_NNAPI, next.useNnapi)
            .putBoolean(KEY_SHARE_TELEMETRY, next.shareAiTelemetry)
            .apply()
    }

    fun saveSession(token: String, id: String, email: String, displayName: String) {
        securePrefs.edit()
            .putString(KEY_ACCESS_TOKEN, token)
            .putString(KEY_USER_ID, id)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_NAME, displayName)
            .apply()
        offlineGuestMode = false
    }

    fun clearSession() {
        securePrefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_USER_NAME)
            .apply()
        offlineGuestMode = false
    }

    private fun loadConfig(): AccessibilityConfig {
        return AccessibilityConfig(
            voiceGuidanceEnabled = settingsPrefs.getBoolean(KEY_VOICE_ENABLED, true),
            speechRate = settingsPrefs.getFloat(KEY_SPEECH_RATE, 1.15f),
            speechPitch = settingsPrefs.getFloat(KEY_SPEECH_PITCH, 1.0f),
            speechVolume = settingsPrefs.getFloat(KEY_SPEECH_VOLUME, 1.0f).coerceIn(0.2f, 1.0f),
            speechLanguageTag = settingsPrefs.getString(KEY_SPEECH_LANG, "en-US") ?: "en-US",
            voiceNavigationHintsEnabled = settingsPrefs.getBoolean(KEY_VOICE_NAV_HINTS, true),
            preferOfflineSpeech = settingsPrefs.getBoolean(KEY_PREFER_OFFLINE_STT, true),
            vibrationEnabled = settingsPrefs.getBoolean(KEY_VIBRATION, true),
            ultraHighContrast = settingsPrefs.getBoolean(KEY_ULTRA_CONTRAST, false),
            largeTextBoost = settingsPrefs.getBoolean(KEY_LARGE_TEXT, false),
            coordinateWithTalkBack = settingsPrefs.getBoolean(KEY_TALKBACK_COORD, true),
            confidenceThreshold = settingsPrefs.getFloat(KEY_CONFIDENCE, 0.35f),
            alertCooldownSeconds = settingsPrefs.getInt(KEY_COOLDOWN_SEC, 4),
            nearbyRadiusMeters = settingsPrefs.getInt(KEY_NEARBY_RADIUS, 500),
            minSeverity = settingsPrefs.getString(KEY_MIN_SEVERITY, "LOW") ?: "LOW",
            useNnapi = settingsPrefs.getBoolean(KEY_USE_NNAPI, false),
            shareAiTelemetry = settingsPrefs.getBoolean(KEY_SHARE_TELEMETRY, false)
        )
    }

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "pathsense_secure_session",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences("pathsense_secure_session_fallback", Context.MODE_PRIVATE)
        }
    }

    companion object {
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_GUEST_MODE = "offline_guest_mode"
        private const val KEY_BASE_URL = "server_base_url"
        private const val KEY_IMPORTED_MODEL_PATH = "imported_model_path"
        private const val KEY_IMPORTED_MODEL_LABEL = "imported_model_label"

        private const val KEY_VOICE_ENABLED = "voice_enabled"
        private const val KEY_SPEECH_RATE = "speech_rate"
        private const val KEY_SPEECH_PITCH = "speech_pitch"
        private const val KEY_SPEECH_VOLUME = "speech_volume"
        private const val KEY_SPEECH_LANG = "speech_language_tag"
        private const val KEY_VOICE_NAV_HINTS = "voice_navigation_hints"
        private const val KEY_PREFER_OFFLINE_STT = "prefer_offline_stt"
        private const val KEY_VIBRATION = "vibration_enabled"
        private const val KEY_ULTRA_CONTRAST = "ultra_contrast"
        private const val KEY_LARGE_TEXT = "large_text"
        private const val KEY_TALKBACK_COORD = "talkback_coord"
        private const val KEY_CONFIDENCE = "confidence_threshold"
        private const val KEY_COOLDOWN_SEC = "cooldown_seconds"
        private const val KEY_NEARBY_RADIUS = "nearby_radius_m"
        private const val KEY_MIN_SEVERITY = "min_severity"
        private const val KEY_USE_NNAPI = "use_nnapi"
        private const val KEY_SHARE_TELEMETRY = "share_telemetry"

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().ifEmpty { BuildConfig.DEFAULT_BASE_URL }
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
            return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
        }
    }
}
