package com.pathsense.ai.accessibility

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.accessibility.AccessibilityManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    private var tts: TextToSpeech? = null
    private var speechRate: Float = 1.15f
    private var speechPitch: Float = 1.0f

    init {
        tts = TextToSpeech(appContext) { result ->
            if (result == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    val langStatus = engine.setLanguage(Locale.US)
                    if (langStatus == TextToSpeech.LANG_MISSING_DATA ||
                        langStatus == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        engine.setLanguage(Locale.getDefault())
                    }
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
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                        }
                    })
                    _status.value = TtsStatus.READY
                }
            } else {
                _status.value = TtsStatus.UNAVAILABLE
            }
        }
    }

    fun updateVoiceParameters(rate: Float, pitch: Float) {
        speechRate = rate.coerceIn(0.6f, 2.0f)
        speechPitch = pitch.coerceIn(0.6f, 1.6f)
        tts?.setSpeechRate(speechRate)
        tts?.setPitch(speechPitch)
    }

    fun isTalkBackActive(): Boolean {
        return accessibilityManager?.isEnabled == true &&
            accessibilityManager.isTouchExplorationEnabled
    }

    fun speakHazardAlert(
        text: String,
        urgent: Boolean,
        voiceEnabled: Boolean
    ) {
        if (!voiceEnabled || text.isBlank()) return
        _lastSpokenText.value = text
        if (_status.value != TtsStatus.READY) return

        val queueMode = if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        tts?.speak(text, queueMode, params, "hazard-${UUID.randomUUID()}")
    }

    fun speakUiAnnouncement(
        text: String,
        voiceEnabled: Boolean,
        coordinateWithTalkBack: Boolean
    ) {
        if (!voiceEnabled || text.isBlank()) return
        if (coordinateWithTalkBack && isTalkBackActive()) {
            // TalkBack reads liveRegion/accessibility announcements directly without collision.
            return
        }
        if (_status.value != TtsStatus.READY) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ui-${UUID.randomUUID()}")
    }

    fun repeatLastAlert(voiceEnabled: Boolean) {
        val last = _lastSpokenText.value
        if (last.isNullOrBlank()) {
            speakHazardAlert("No hazard alert has been announced yet.", urgent = true, voiceEnabled = voiceEnabled)
        } else {
            speakHazardAlert(last, urgent = true, voiceEnabled = voiceEnabled)
        }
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
}
