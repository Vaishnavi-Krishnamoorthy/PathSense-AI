package com.pathsense.ai.voice

import android.speech.SpeechRecognizer
import com.pathsense.ai.accessibility.HazardTtsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRecognitionAndTtsTest {

    @Test
    fun mapSpeechError_handlesMicPermissionNoiseAndNetworkFailures() {
        val micDenied = VoiceRecognitionManager.mapSpeechError(
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            peakRmsDb = 0f
        )
        assertTrue(micDenied.spokenMessage.contains("Microphone permission"))
        assertFalse(micDenied.isNoiseIssue)

        val highNoise = VoiceRecognitionManager.mapSpeechError(
            SpeechRecognizer.ERROR_NO_MATCH,
            peakRmsDb = 10.5f
        )
        assertTrue(highNoise.isNoiseIssue)
        assertTrue(highNoise.spokenMessage.contains("background noise", ignoreCase = true))

        val networkErr = VoiceRecognitionManager.mapSpeechError(
            SpeechRecognizer.ERROR_NETWORK,
            peakRmsDb = 1.0f
        )
        assertTrue(networkErr.isNetworkIssue)
        assertTrue(networkErr.spokenMessage.contains("Offline", ignoreCase = true))

        val timeout = VoiceRecognitionManager.mapSpeechError(
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            peakRmsDb = 0f
        )
        assertTrue(timeout.spokenMessage.contains("No speech detected"))
    }

    @Test
    fun highNoiseThreshold_detectsElevatedAmbientRms() {
        assertFalse(VoiceRecognitionManager.isHighNoiseLevel(3.0f))
        assertTrue(VoiceRecognitionManager.isHighNoiseLevel(9.0f))
    }

    @Test
    fun ttsParameterHelpers_clampRatePitchVolumeAndLanguage() {
        assertEquals(0.6f, HazardTtsEngine.clampSpeechRate(0.1f), 1e-5f)
        assertEquals(2.0f, HazardTtsEngine.clampSpeechRate(3.0f), 1e-5f)
        assertEquals(0.2f, HazardTtsEngine.clampSpeechVolume(0.0f), 1e-5f)
        assertEquals(1.0f, HazardTtsEngine.clampSpeechVolume(1.5f), 1e-5f)
        assertEquals(0.6f, HazardTtsEngine.clampSpeechPitch(0.2f), 1e-5f)
        assertEquals("en-US", HazardTtsEngine.normalizeLanguageTag("  "))
        assertEquals("en-IN", HazardTtsEngine.normalizeLanguageTag(" en-IN "))
    }
}
