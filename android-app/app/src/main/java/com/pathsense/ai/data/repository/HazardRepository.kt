package com.pathsense.ai.data.repository

import com.pathsense.ai.data.local.SessionPreferences
import com.pathsense.ai.data.model.AIDetectedHazardDto
import com.pathsense.ai.data.model.AIDetectionCreateRequest
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.GeoLocationDto
import com.pathsense.ai.data.model.GpsState
import com.pathsense.ai.data.model.HazardCategoryRead
import com.pathsense.ai.data.model.HazardCreateRequest
import com.pathsense.ai.data.model.HazardRead
import com.pathsense.ai.data.model.HazardSeverity
import com.pathsense.ai.data.model.ReportSubmissionResponse
import com.pathsense.ai.data.model.VerificationCreateRequest
import com.pathsense.ai.data.model.VerificationRead
import com.pathsense.ai.data.remote.RetrofitClientFactory

class HazardRepository(
    private val preferences: SessionPreferences,
    private val clientFactory: RetrofitClientFactory
) {
    suspend fun getCategories(): Result<List<HazardCategoryRead>> {
        return try {
            val response = clientFactory.service().getCategories()
            if (response.isSuccessful) {
                val items = response.body().orEmpty()
                Result.success(items.ifEmpty { DEFAULT_CATEGORIES })
            } else {
                Result.success(DEFAULT_CATEGORIES)
            }
        } catch (_: Exception) {
            Result.success(DEFAULT_CATEGORIES)
        }
    }

    suspend fun fetchNearbyHazards(
        latitude: Double,
        longitude: Double,
        radiusMeters: Int,
        minSeverity: String? = null
    ): Result<List<HazardRead>> {
        return try {
            val response = clientFactory.service().getNearbyHazards(
                latitude = latitude,
                longitude = longitude,
                radiusMeters = radiusMeters.coerceIn(1, 50_000),
                severity = null // Filter client-side for >= minSeverity so higher tiers remain visible
            )
            if (response.isSuccessful) {
                val minRank = HazardSeverity.fromWire(minSeverity).rank
                val filtered = response.body().orEmpty().filter {
                    HazardSeverity.fromWire(it.severity).rank >= minRank
                }
                Result.success(filtered)
            } else {
                Result.failure(IllegalStateException(RetrofitClientFactory.parseErrorMessage(response)))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitCommunityReport(
        category: String,
        description: String,
        latitude: Double,
        longitude: Double,
        severity: String,
        direction: String?,
        distanceCategory: String?
    ): Result<ReportSubmissionResponse> {
        return try {
            val response = clientFactory.service().submitReport(
                HazardCreateRequest(
                    category = category,
                    description = description.trim(),
                    latitude = latitude,
                    longitude = longitude,
                    severity = severity,
                    confidence = 1.0,
                    direction = direction,
                    distanceCategory = distanceCategory
                )
            )
            if (response.isSuccessful) {
                val body = response.body()
                    ?: return Result.failure(IllegalStateException("Empty report response"))
                Result.success(body)
            } else {
                Result.failure(IllegalStateException(RetrofitClientFactory.parseErrorMessage(response)))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyHazard(
        hazardId: String,
        vote: String,
        note: String? = null
    ): Result<VerificationRead> {
        return try {
            val response = clientFactory.service().verifyHazard(
                hazardId = hazardId,
                body = VerificationCreateRequest(status = vote, note = note)
            )
            if (response.isSuccessful) {
                val body = response.body()
                    ?: return Result.failure(IllegalStateException("Empty verification response"))
                Result.success(body)
            } else {
                Result.failure(IllegalStateException(RetrofitClientFactory.parseErrorMessage(response)))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordAiDetections(
        detections: List<DetectedHazard>,
        gps: GpsState
    ): Result<Unit> {
        if (detections.isEmpty() || !gps.hasFix || preferences.accessToken.isNullOrBlank()) {
            return Result.success(Unit)
        }
        val payload = buildAiDetectionPayload(detections, gps.latitude!!, gps.longitude!!)
            ?: return Result.success(Unit)
        return try {
            val response = clientFactory.service().recordAiDetection(payload)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException(RetrofitClientFactory.parseErrorMessage(response)))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        val DEFAULT_CATEGORIES = listOf(
            HazardCategoryRead("pothole", "Pothole"),
            HazardCategoryRead("obstacle", "Obstacle"),
            HazardCategoryRead("construction", "Construction"),
            HazardCategoryRead("stairs", "Stairs"),
            HazardCategoryRead("blocked_path", "Blocked path"),
            HazardCategoryRead("uneven_surface", "Uneven surface"),
            HazardCategoryRead("traffic", "Traffic"),
            HazardCategoryRead("other", "Other")
        )

        fun buildAiDetectionPayload(
            detections: List<DetectedHazard>,
            latitude: Double,
            longitude: Double
        ): AIDetectionCreateRequest? {
            val validDtos = detections.mapNotNull { d ->
                val x1 = d.bbox.x1.coerceAtLeast(0f)
                val y1 = d.bbox.y1.coerceAtLeast(0f)
                val x2 = d.bbox.x2.coerceAtLeast(0f)
                val y2 = d.bbox.y2.coerceAtLeast(0f)
                if (x2 <= x1 || y2 <= y1) return@mapNotNull null
                AIDetectedHazardDto(
                    className = d.className,
                    confidence = d.confidence.toDouble().coerceIn(0.0, 1.0),
                    direction = d.direction.wireValue,
                    distanceCategory = d.distanceCategory.wireValue,
                    severity = d.severity.wireUpper,
                    bbox = listOf(x1, y1, x2, y2)
                )
            }
            if (validDtos.isEmpty()) return null
            return AIDetectionCreateRequest(
                detected = true,
                hazards = validDtos.take(100),
                location = GeoLocationDto(latitude = latitude, longitude = longitude)
            )
        }
    }
}
