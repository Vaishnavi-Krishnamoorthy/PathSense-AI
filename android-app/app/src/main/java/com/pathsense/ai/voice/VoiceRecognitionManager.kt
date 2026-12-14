package com.pathsense.ai.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OfflineSpeechCapability {
    ON_DEVICE_AVAILABLE,
    SYSTEM_RECOGNIZER_WITH_OFFLINE_HINT,
    UNAVAILABLE
}

sealed class VoiceListeningState {
    data object Idle : VoiceListeningState()
    data object PermissionRequired : VoiceListeningState()
    data class Listening(val rmsDb: Float = 0f, val highBackgroundNoise: Boolean = false) : VoiceListeningState()
    data object Processing : VoiceListeningState()
    data class Error(
        val spokenMessage: String,
        val isNetworkIssue: Boolean = false,
        val isNoiseIssue: Boolean = false
    ) : VoiceListeningState()
}

class VoiceRecognitionManager(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _listeningState = MutableStateFlow<VoiceListeningState>(VoiceListeningState.Idle)
    val listeningState: StateFlow<VoiceListeningState> = _listeningState.asStateFlow()

    private val _offlineCapability = MutableStateFlow(detectCapabilityInternal())
    val offlineCapability: StateFlow<OfflineSpeechCapability> = _offlineCapability.asStateFlow()

    private val _transcripts = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val transcripts: SharedFlow<String> = _transcripts.asSharedFlow()

    private var recognizer: SpeechRecognizer? = null
    private var usingOnDeviceRecognizer = false
    private var peakRmsDb: Float = -2f
    private var activeSession = false

    fun hasMicrophonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshCapability(): OfflineSpeechCapability {
        val cap = detectCapabilityInternal()
        _offlineCapability.value = cap
        return cap
    }

    fun startListening(
        languageTag: String = "en-US",
        preferOffline: Boolean = true
    ) {
        if (!hasMicrophonePermission()) {
            _listeningState.value = VoiceListeningState.PermissionRequired
            return
        }
        val cap = refreshCapability()
        if (cap == OfflineSpeechCapability.UNAVAILABLE) {
            _listeningState.value = VoiceListeningState.Error(
                spokenMessage = "Speech recognition service is unavailable on this device. Visual and TalkBack controls remain active."
            )
            return
        }

        mainHandler.post {
            try {
                destroyRecognizerLocked()
                peakRmsDb = -2f
                activeSession = true

                val canUseOnDevice = preferOffline &&
                    cap == OfflineSpeechCapability.ON_DEVICE_AVAILABLE &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

                usingOnDeviceRecognizer = canUseOnDevice
                recognizer = if (canUseOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(appContext)
                }

                recognizer?.setRecognitionListener(createListener())

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                }

                _listeningState.value = VoiceListeningState.Listening(rmsDb = 0f, highBackgroundNoise = false)
                recognizer?.startListening(intent)
            } catch (_: Exception) {
                activeSession = false
                _listeningState.value = VoiceListeningState.Error(
                    spokenMessage = "Could not start microphone recognition. Please try again."
                )
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            activeSession = false
            try {
                recognizer?.stopListening()
            } catch (_: Exception) {
                // Ignore stop failure.
            }
            _listeningState.value = VoiceListeningState.Idle
        }
    }

    fun cancelAndDestroy() {
        mainHandler.post {
            activeSession = false
            destroyRecognizerLocked()
            _listeningState.value = VoiceListeningState.Idle
        }
    }

    private fun destroyRecognizerLocked() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
            // Ignore cleanup failure.
        } finally {
            recognizer = null
        }
    }

    private fun detectCapabilityInternal(): OfflineSpeechCapability {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                if (SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
                    return OfflineSpeechCapability.ON_DEVICE_AVAILABLE
                }
            } catch (_: Exception) {
                // Fall back to standard recognition check.
            }
        }
        return if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
            OfflineSpeechCapability.SYSTEM_RECOGNIZER_WITH_OFFLINE_HINT
        } else {
            OfflineSpeechCapability.UNAVAILABLE
        }
    }

    private fun createListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _listeningState.value = VoiceListeningState.Listening(
                    rmsDb = 0f,
                    highBackgroundNoise = isHighNoiseLevel(peakRmsDb)
                )
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (!activeSession) return
                if (rmsdB > peakRmsDb) {
                    peakRmsDb = rmsdB
                }
                _listeningState.value = VoiceListeningState.Listening(
                    rmsDb = rmsdB,
                    highBackgroundNoise = isHighNoiseLevel(rmsdB)
                )
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                if (activeSession) {
                    _listeningState.value = VoiceListeningState.Processing
                }
            }

            override fun onError(error: Int) {
                activeSession = false
                val mapped = mapSpeechError(error, peakRmsDb)
                _listeningState.value = mapped
            }

            override fun onResults(results: Bundle?) {
                activeSession = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val best = matches.firstOrNull()?.trim().orEmpty()
                if (best.isEmpty()) {
                    _listeningState.value = VoiceListeningState.Error(
                        spokenMessage = "I did not catch that. Please tap Speak Command and try again."
                    )
                } else {
                    _listeningState.value = VoiceListeningState.Idle
                    _transcripts.tryEmit(best)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
    }

    companion object {
        const val HIGH_NOISE_RMS_THRESHOLD = 8.5f

        fun isHighNoiseLevel(rmsDb: Float): Boolean = rmsDb >= HIGH_NOISE_RMS_THRESHOLD

        fun mapSpeechError(errorCode: Int, peakRmsDb: Float = 0f): VoiceListeningState.Error {
            val highNoise = isHighNoiseLevel(peakRmsDb)
            return when (errorCode) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceListeningState.Error(
                    spokenMessage = "Microphone permission is required for voice commands."
                )
                SpeechRecognizer.ERROR_NO_MATCH -> if (highNoise) {
                    VoiceListeningState.Error(
                        spokenMessage = "High background noise detected. Move to a quieter spot or speak closer to the microphone.",
                        isNoiseIssue = true
                    )
                } else {
                    VoiceListeningState.Error(
                        spokenMessage = "I did not catch that. Please speak clearly after tapping Speak Command."
                    )
                }
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceListeningState.Error(
                    spokenMessage = "No speech detected. Tap Speak Command when ready."
                )
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> VoiceListeningState.Error(
                    spokenMessage = "Speech recognition needs internet or an offline speech pack. Offline button commands, help, back, and repeat still work.",
                    isNetworkIssue = true
                )
                SpeechRecognizer.ERROR_AUDIO -> VoiceListeningState.Error(
                    spokenMessage = "Microphone audio error. Check that no other app is recording."
                )
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceListeningState.Error(
                    spokenMessage = "Speech recognizer is busy. Please wait a moment and try again."
                )
                else -> VoiceListeningState.Error(
                    spokenMessage = "Speech recognition failed. Tap Speak Command or use TalkBack buttons."
                )
            }
        }
    }
}
