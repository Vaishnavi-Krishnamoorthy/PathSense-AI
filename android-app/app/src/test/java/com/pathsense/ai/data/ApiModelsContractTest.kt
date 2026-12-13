package com.pathsense.ai.data

import com.google.gson.Gson
import com.pathsense.ai.data.local.SessionPreferences
import com.pathsense.ai.data.model.BoundingBox
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.DistanceCategory
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardSeverity
import com.pathsense.ai.data.model.UserPreferenceUpdate
import com.pathsense.ai.data.repository.HazardRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ApiModelsContractTest {

    @Test
    fun normalizeBaseUrl_handlesTrailingSlashAndDefaultScheme() {
        assertEquals("http://192.168.1.25:8000/", SessionPreferences.normalizeBaseUrl("192.168.1.25:8000"))
        assertEquals("https://api.pathsense.org/", SessionPreferences.normalizeBaseUrl("https://api.pathsense.org"))
    }

    @Test
    fun buildAiDetectionPayload_filtersInvalidBoxesAndEnforcesBackendSchema() {
        val valid = DetectedHazard(
            className = "pothole",
            confidence = 0.87f,
            bbox = BoundingBox(10f, 20f, 110f, 220f),
            direction = HazardDirection.CENTER,
            severity = HazardSeverity.HIGH,
            distanceCategory = DistanceCategory.NEAR
        )
        val degenerate = DetectedHazard(
            className = "pothole",
            confidence = 0.6f,
            bbox = BoundingBox(50f, 50f, 50f, 90f), // zero width -> invalid on backend!
            direction = HazardDirection.LEFT,
            severity = HazardSeverity.LOW
        )

        val payload = HazardRepository.buildAiDetectionPayload(
            detections = listOf(valid, degenerate),
            latitude = 12.9716,
            longitude = 77.5946
        )
        assertNotNull(payload)
        assertEquals(true, payload!!.detected)
        assertEquals(1, payload.hazards.size)
        assertEquals("HIGH", payload.hazards[0].severity)
        assertEquals("near", payload.hazards[0].distanceCategory)
        assertEquals(12.9716, payload.location!!.latitude, 1e-6)

        val emptyPayload = HazardRepository.buildAiDetectionPayload(
            detections = listOf(degenerate),
            latitude = 12.9716,
            longitude = 77.5946
        )
        assertNull(emptyPayload)
    }

    @Test
    fun userPreferenceUpdate_omitsNullFieldsForBackendValidator() {
        val update = UserPreferenceUpdate(
            accessibleMode = true,
            voiceGuidanceEnabled = true,
            notificationRadiusM = 500,
            minSeverity = "MEDIUM",
            categoryFilters = null
        )
        val json = Gson().toJson(update)
        assertFalse("Explicit null must not be sent to FastAPI UserPreferenceUpdate", json.contains("category_filters"))
        assertFalse(json.contains(":null"))
    }
}
