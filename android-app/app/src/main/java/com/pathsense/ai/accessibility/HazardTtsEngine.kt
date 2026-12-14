package com.pathsense.ai.accessibility

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

enum class TtsStatus {
    INITIALIZING,
    READY,
    UNAVAILABLE
}

class HazardTtsEngine(context: Context) {

    private val appContext = context.applicationContext
    private val accessibilityManager =
        appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager

    private val _status = MutableStateFlow(TtsStatus.INITIALIZING)
    val status: StateFlow<TtsStatus> = _status.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _lastSpokenText = MutableStateFlow<String?>(null)
    val lastSpokenText: StateFlow<String?> = _lastSpokenText.asStateFlow()

    private val _lastInstructionText = MutableStateFlow<String?>(null)
    val lastInstructionText: StateFlow<String?> = _lastInstructionText.asStateFlow()

    private val _availableLanguageTags = MutableStateFlow(listOf("en-US", "en-GB", "en-IN"))
    val availableLanguageTags: StateFlow<List<String>> = _availableLanguageTags.asStateFlow()

    private val _utteranceCompleted = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val utteranceCompleted: SharedFlow<String> = _utteranceCompleted.asSharedFlow()

    private var tts: TextToSpeech? = null
    private var speechRate: Float = 1.15f
    private var speechPitch: Float = 1.0f
    private var speechVolume: Float = 1.0f
    private var languageTag: String = "en-US"

    init {
        tts = TextToSpeech(appContext) { result ->
            if (result == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    applyLanguageInternal(engine, languageTag)
                    discoverAvailableLanguages(engine)
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    engine.setSpeechRate(speechRate)
                    engine.setPitch(speechPitch)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            if (utteranceId != null) {
                                _utteranceCompleted.tryEmit(utteranceId)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            if (utteranceId != null) {
                                _utteranceCompleted.tryEmit(utteranceId)
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                            if (utteranceId != null) {
                                _utteranceCompleted.tryEmit(utteranceId)
                            }
                        }
                    })
                    _status.value = TtsStatus.READY
                }
            } else {
                _status.value = TtsStatus.UNAVAILABLE
            }
        }
    }

    fun updateVoiceParameters(
        rate: Float,
        pitch: Float,
        volume: Float = speechVolume,
        langTag: String = languageTag
    ) {
        speechRate = clampSpeechRate(rate)
        speechPitch = clampSpeechPitch(pitch)
        speechVolume = clampSpeechVolume(volume)
        tts?.setSpeechRate(speechRate)
        tts?.setPitch(speechPitch)
        val normalizedTag = normalizeLanguageTag(langTag)
        if (normalizedTag != languageTag) {
            languageTag = normalizedTag
            tts?.let { applyLanguageInternal(it, normalizedTag) }
        }
    }

    fun isTalkBackActive(): Boolean {
        return accessibilityManager?.isEnabled == true &&
            accessibilityManager.isTouchExplorationEnabled
    }

    fun speakHazardAlert(
        text: String,
        urgent: Boolean,
        voiceEnabled: Boolean
    ): String? {
        if (!voiceEnabled || text.isBlank()) return null
        _lastSpokenText.value = text
        if (_status.value != TtsStatus.READY) return null

        val utteranceId = "hazard-${UUID.randomUUID()}"
        val queueMode = if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(text, queueMode, volumeBundle(), utteranceId)
        return utteranceId
    }

    fun speakInstruction(
        text: String,
        voiceEnabled: Boolean,
        flush: Boolean = true
    ): String? {
        if (text.isBlank()) return null
        _lastInstructionText.value = text
        _lastSpokenText.value = text
        if (!voiceEnabled || _status.value != TtsStatus.READY) return null

        val utteranceId = "instruction-${UUID.randomUUID()}"
        val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(text, queueMode, volumeBundle(), utteranceId)
        return utteranceId
    }

    fun speakUiAnnouncement(
        text: String,
        voiceEnabled: Boolean,
        coordinateWithTalkBack: Boolean
    ) {
        if (!voiceEnabled || text.isBlank()) return
        if (coordinateWithTalkBack && isTalkBackActive()) {
            return
        }
        if (_status.value != TtsStatus.READY) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, volumeBundle(), "ui-${UUID.randomUUID()}")
    }

    fun repeatLastAlert(voiceEnabled: Boolean) {
        val last = _lastSpokenText.value
        if (last.isNullOrBlank()) {
            speakHazardAlert("No hazard alert has been announced yet.", urgent = true, voiceEnabled = voiceEnabled)
        } else {
            speakHazardAlert(last, urgent = true, voiceEnabled = voiceEnabled)
        }
    }

    fun repeatInstructions(voiceEnabled: Boolean, fallbackInstruction: String) {
        val text = _lastInstructionText.value ?: fallbackInstruction
        speakInstruction(text, voiceEnabled = voiceEnabled, flush = true)
    }

    fun stop() {
        tts?.stop()
        _isSpeaking.value = false
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
            // Ignore shutdown errors.
        } finally {
            tts = null
        }
    }

    private fun volumeBundle(): Bundle {
        return Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, speechVolume)
        }
    }

    private fun applyLanguageInternal(engine: TextToSpeech, tag: String) {
        val locale = Locale.forLanguageTag(normalizeLanguageTag(tag))
        val res = engine.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            val fallback = engine.setLanguage(Locale.US)
            if (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.getDefault())
            }
        }
    }

    private fun discoverAvailableLanguages(engine: TextToSpeech) {
        try {
            val supported = engine.availableLanguages
                ?.asSequence()
                ?.map { it.toLanguageTag() }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.sorted()
                ?.take(12)
                ?.toList()
                .orEmpty()
            if (supported.isNotEmpty()) {
                val prioritized = (PREFERRED_LANGUAGE_TAGS.filter { it in supported } + supported)
                    .distinct()
                    .take(10)
                _availableLanguageTags.value = prioritized
            }
        } catch (_: Exception) {
            // Keep default language list when OEM TTS provider throws.
        }
    }

    companion object {
        private val PREFERRED_LANGUAGE_TAGS = listOf("en-US", "en-GB", "en-IN", "es-ES", "fr-FR", "hi-IN")

        fun clampSpeechRate(rate: Float): Float = rate.coerceIn(0.6f, 2.0f)
        fun clampSpeechPitch(pitch: Float): Float = pitch.coerceIn(0.6f, 1.6f)
        fun clampSpeechVolume(volume: Float): Float = volume.coerceIn(0.2f, 1.0f)

        fun normalizeLanguageTag(tag: String?): String {
            val cleaned = tag?.trim().orEmpty()
            return if (cleaned.isEmpty()) "en-US" else cleaned
        }
    }
}
