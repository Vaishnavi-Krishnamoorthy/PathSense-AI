package com.pathsense.ai.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandParserTest {

    @Test
    fun requiredVoiceNavigationCommands_parseToExpectedIntents() {
        assertEquals(VoiceIntent.NavigateHome, VoiceCommandParser.parse("Open home"))
        assertEquals(VoiceIntent.GoBack, VoiceCommandParser.parse("Go back"))
        assertEquals(VoiceIntent.SearchNearbyHazards(null), VoiceCommandParser.parse("Find nearby hazards"))
        assertEquals(VoiceIntent.StartHazardReport(null), VoiceCommandParser.parse("Report a hazard"))
        assertEquals(VoiceIntent.StartRouteNavigation(null), VoiceCommandParser.parse("Start navigation"))
        assertEquals(VoiceIntent.OpenProfile, VoiceCommandParser.parse("Open my profile"))
        assertEquals(VoiceIntent.OpenSettings, VoiceCommandParser.parse("Open settings"))
        assertEquals(VoiceIntent.RepeatInstructions, VoiceCommandParser.parse("Repeat instructions"))
        assertEquals(VoiceIntent.Help, VoiceCommandParser.parse("Help me"))
    }

    @Test
    fun nearbyHazardSearchQueries_extractCategoryFilters() {
        assertEquals(
            VoiceIntent.SearchNearbyHazards(null),
            VoiceCommandParser.parse("Find hazards near me.")
        )
        assertEquals(
            VoiceIntent.SearchNearbyHazards("pothole"),
            VoiceCommandParser.parse("Are there any potholes nearby?")
        )
        assertEquals(
            VoiceIntent.SearchNearbyHazards("stairs"),
            VoiceCommandParser.parse("Are there any stairs near me?")
        )
        assertEquals(VoiceIntent.NextHazard, VoiceCommandParser.parse("Tell me about the next hazard."))
        assertEquals(VoiceIntent.RepeatLastAlert, VoiceCommandParser.parse("Repeat"))
    }

    @Test
    fun hazardReportAndDestinationParsing_handleNaturalPhrases() {
        assertEquals(
            VoiceIntent.StartHazardReport("pothole"),
            VoiceCommandParser.parse("Report a pothole.")
        )
        assertEquals(
            VoiceIntent.StartHazardReport("blocked_path"),
            VoiceCommandParser.parse("Report blocked path")
        )
        assertEquals(
            VoiceIntent.StartRouteNavigation("City Library"),
            VoiceCommandParser.parse("Navigate to City Library")
        )
        assertEquals(VoiceIntent.StopRouteNavigation, VoiceCommandParser.parse("Stop navigation"))
        assertEquals(VoiceIntent.AnnounceLocationAndRoute, VoiceCommandParser.parse("Where am I"))
    }

    @Test
    fun emergencyAndSpeechControls_parseSafely() {
        assertEquals(
            VoiceIntent.RequestEmergencyAssistance,
            VoiceCommandParser.parse("Emergency assistance")
        )
        assertEquals(
            VoiceIntent.ConfirmEmergencyAssistance,
            VoiceCommandParser.parse("Confirm emergency")
        )
        assertEquals(VoiceIntent.AdjustSpeechRate(+0.15f), VoiceCommandParser.parse("Speak faster"))
        assertEquals(VoiceIntent.AdjustSpeechVolume(-0.15f), VoiceCommandParser.parse("Quieter"))
        assertEquals(VoiceIntent.SetVoiceGuidance(false), VoiceCommandParser.parse("Mute voice"))
    }

    @Test
    fun offlineCapableClassification_separatesLocalFromNetworkCommands() {
        assertTrue(VoiceCommandParser.isOfflineCapable(VoiceIntent.Help))
        assertTrue(VoiceCommandParser.isOfflineCapable(VoiceIntent.GoBack))
        assertTrue(VoiceCommandParser.isOfflineCapable(VoiceIntent.RepeatInstructions))
        assertTrue(VoiceCommandParser.isOfflineCapable(VoiceIntent.NavigateHome))
        assertTrue(VoiceCommandParser.isOfflineCapable(VoiceIntent.RequestEmergencyAssistance))
        assertFalse(VoiceCommandParser.isOfflineCapable(VoiceIntent.SearchNearbyHazards(null)))
        assertFalse(VoiceCommandParser.isOfflineCapable(VoiceIntent.StartHazardReport("pothole")))
        assertNull(VoiceCommandParser.extractCategory("hello world"))
    }
}
