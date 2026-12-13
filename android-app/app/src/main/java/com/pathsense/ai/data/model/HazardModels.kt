package com.pathsense.ai.data.model

import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName

enum class HazardDirection(val wireValue: String, val spokenPhrase: String) {
    LEFT("left", "on your left"),
    CENTER("center", "ahead"),
    RIGHT("right", "on your right")
}

enum class HazardSeverity(val wireLower: String, val wireUpper: String, val rank: Int) {
    LOW("low", "LOW", 1),
    MEDIUM("medium", "MEDIUM", 2),
    HIGH("high", "HIGH", 3),
    CRITICAL("critical", "CRITICAL", 4);

    companion object {
        fun fromWire(value: String?): HazardSeverity {
            return when (value?.trim()?.lowercase()) {
                "critical" -> CRITICAL
                "high" -> HIGH
                "medium" -> MEDIUM
                else -> LOW
            }
        }
    }
}

enum class DistanceCategory(val wireValue: String) {
    NEAR("near"),
    MEDIUM("medium"),
    FAR("far")
}

data class BoundingBox(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float
) {
    val width: Float get() = (x2 - x1).coerceAtLeast(0f)
    val height: Float get() = (y2 - y1).coerceAtLeast(0f)
    val centerX: Float get() = (x1 + x2) / 2f
    val centerY: Float get() = (y1 + y2) / 2f
    val area: Float get() = width * height
}

data class DetectedHazard(
    val className: String,
    val confidence: Float,
    val bbox: BoundingBox,
    val direction: HazardDirection,
    val severity: HazardSeverity,
    val distanceMeters: Float? = null,
    val distanceCategory: DistanceCategory = DistanceCategory.MEDIUM,
    val heightFraction: Float = 0f
)

data class ImageDimensions(
    val width: Int,
    val height: Int
)

data class DetectionFrameResult(
    @SerializedName("schema_version") val schemaVersion: String = "1.0",
    @SerializedName("frame_id") val frameId: String? = null,
    val image: ImageDimensions,
    @SerializedName("inference_ms") val inferenceMs: Double,
    val objects: List<DetectedHazard>
) {
    /**
     * Serializes to Member 1's exact inference JSON contract from `ai-engine/src/pathsense_ai/engine.py`.
     */
    fun toContractJson(): String {
        val contractObjects = objects.map { obj ->
            mapOf(
                "class_name" to obj.className,
                "confidence" to obj.confidence,
                "bbox_xyxy" to listOf(
                    obj.bbox.x1.toInt(),
                    obj.bbox.y1.toInt(),
                    obj.bbox.x2.toInt(),
                    obj.bbox.y2.toInt()
                ),
                "direction" to obj.direction.wireValue,
                "severity" to obj.severity.wireLower,
                "distance_m" to obj.distanceMeters
            )
        }
        val payload = mapOf(
            "schema_version" to schemaVersion,
            "frame_id" to frameId,
            "image" to mapOf("width" to image.width, "height" to image.height),
            "inference_ms" to inferenceMs,
            "objects" to contractObjects
        )
        return GsonBuilder().serializeNulls().create().toJson(payload)
    }
}

sealed class ModelState {
    data object Uninitialized : ModelState()
    data class Loaded(
        val sourceLabel: String,
        val inputSize: Int,
        val classNames: List<String>,
        val usingNnapi: Boolean
    ) : ModelState()

    data class Missing(val reason: String) : ModelState()
    data class Error(val message: String) : ModelState()
}

enum class GpsStatus {
    PERMISSION_REQUIRED,
    DISABLED,
    SEARCHING,
    LOCKED
}

data class GpsState(
    val status: GpsStatus = GpsStatus.SEARCHING,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val bearingDegrees: Float? = null,
    val speedMps: Float? = null,
    val provider: String? = null,
    val updatedAtMillis: Long? = null
) {
    val hasFix: Boolean get() = status == GpsStatus.LOCKED && latitude != null && longitude != null
}
