package com.pathsense.ai.ai

import com.pathsense.ai.data.model.BoundingBox
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.DistanceCategory
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardSeverity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

object YoloPostProcessor {

    val DEFAULT_CLASS_NAMES = listOf(
        "open_manhole",
        "pothole",
        "broken_pavement",
        "parked_motorcycle",
        "construction_barrier",
        "stairs",
        "other_sidewalk_obstacle"
    )

    val SUPPORTED_CLASSES = DEFAULT_CLASS_NAMES.toSet()

    private val HIGH_RISK_CLASSES = setOf(
        "open_manhole",
        "stairs",
        "pothole",
        "broken_pavement"
    )

    private val CLASS_ALIASES = mapOf(
        "manhole" to "open_manhole",
        "motorcycle" to "parked_motorcycle",
        "motorbike" to "parked_motorcycle",
        "barrier" to "construction_barrier",
        "stairs" to "stairs",
        "staircase" to "stairs",
        "potholes" to "pothole",
        "crack" to "broken_pavement",
        "road_damage" to "broken_pavement"
    )

    data class RawBox(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val confidence: Float,
        val classId: Int
    )

    fun normalizeClassName(rawName: String): String {
        val normalized = rawName.trim().lowercase().replace(" ", "_").replace("-", "_")
        val mapped = CLASS_ALIASES[normalized] ?: normalized
        return if (mapped in SUPPORTED_CLASSES) mapped else "other_sidewalk_obstacle"
    }

    /**
     * Parses Ultralytics ONNX metadata `"names"` (e.g. `{0: 'open_manhole', 1: 'pothole'}`).
     */
    fun parseNamesMetadata(raw: String?): Map<Int, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val regex = Regex("""(\d+)\s*:\s*['"]([^'"]+)['"]""")
        val result = mutableMapOf<Int, String>()
        for (match in regex.findAll(raw)) {
            val id = match.groupValues[1].toIntOrNull() ?: continue
            val name = match.groupValues[2].trim()
            if (name.isNotEmpty()) {
                result[id] = name
            }
        }
        return result
    }

    /**
     * Parses Member 1's `configs/classes.yaml` format into an ordered class list.
     */
    fun parseClassesYaml(yamlContent: String): List<String> {
        val regex = Regex("""^\s*(\d+)\s*:\s*([A-Za-z0-9_-]+)\s*$""", RegexOption.MULTILINE)
        val map = sortedMapOf<Int, String>()
        for (match in regex.findAll(yamlContent)) {
            val id = match.groupValues[1].toIntOrNull() ?: continue
            map[id] = match.groupValues[2].trim()
        }
        return if (map.isEmpty()) DEFAULT_CLASS_NAMES else map.values.toList()
    }

    /**
     * Decodes a 2D YOLO detection prediction matrix `[dim0][dim1]` (with or without batch stripped),
     * runs class-wise NMS, maps back to original pixel coordinates, and derives direction & severity.
     */
    fun decodeAndNms(
        matrix: Array<FloatArray>,
        params: LetterboxParams,
        classNames: Map<Int, String> = DEFAULT_CLASS_NAMES.withIndex().associate { it.index to it.value },
        confidenceThreshold: Float = 0.35f,
        iouThreshold: Float = 0.45f
    ): List<DetectedHazard> {
        if (matrix.isEmpty() || matrix[0].isEmpty()) return emptyList()
        val dim0 = matrix.size
        val dim1 = matrix[0].size
        val expectedFeatures = 4 + classNames.size
        val transposedFeaturesFirst = when {
            dim0 == expectedFeatures && dim1 != expectedFeatures -> true
            dim1 == expectedFeatures && dim0 != expectedFeatures -> false
            else -> dim0 < dim1 && dim0 <= 128
        }

        val numAnchors = if (transposedFeaturesFirst) dim1 else dim0
        val numFeatures = if (transposedFeaturesFirst) dim0 else dim1
        if (numFeatures < 5) return emptyList()

        val candidates = mutableListOf<RawBox>()
        for (anchor in 0 until numAnchors) {
            var bestClass = 0
            var bestScore = -1f
            for (c in 4 until numFeatures) {
                val score = if (transposedFeaturesFirst) matrix[c][anchor] else matrix[anchor][c]
                if (score > bestScore) {
                    bestScore = score
                    bestClass = c - 4
                }
            }
            if (bestScore < confidenceThreshold) continue

            val cx = if (transposedFeaturesFirst) matrix[0][anchor] else matrix[anchor][0]
            val cy = if (transposedFeaturesFirst) matrix[1][anchor] else matrix[anchor][1]
            val w = if (transposedFeaturesFirst) matrix[2][anchor] else matrix[anchor][2]
            val h = if (transposedFeaturesFirst) matrix[3][anchor] else matrix[anchor][3]
            if (w <= 0f || h <= 0f) continue

            candidates.add(
                RawBox(
                    x1 = cx - w / 2f,
                    y1 = cy - h / 2f,
                    x2 = cx + w / 2f,
                    y2 = cy + h / 2f,
                    confidence = bestScore,
                    classId = bestClass
                )
            )
        }

        val kept = nms(candidates, iouThreshold)
        return kept.mapNotNull { box ->
            val maxW = (params.sourceWidth - 1).coerceAtLeast(0).toFloat()
            val maxH = (params.sourceHeight - 1).coerceAtLeast(0).toFloat()
            val x1 = ((box.x1 - params.padLeft) / params.scale).coerceIn(0f, maxW)
            val y1 = ((box.y1 - params.padTop) / params.scale).coerceIn(0f, maxH)
            val x2 = ((box.x2 - params.padLeft) / params.scale).coerceIn(0f, maxW)
            val y2 = ((box.y2 - params.padTop) / params.scale).coerceIn(0f, maxH)
            if (x2 <= x1 || y2 <= y1) return@mapNotNull null

            val centerX = (x1 + x2) / 2f
            val normalizedX = centerX / params.sourceWidth.toFloat()
            val direction = classifyDirection(normalizedX)
            val rawLabel = classNames[box.classId]
                ?: DEFAULT_CLASS_NAMES.getOrNull(box.classId)
                ?: box.classId.toString()
            val label = normalizeClassName(rawLabel)
            val heightFraction = max(0f, (y2 - y1) / params.sourceHeight.toFloat())
            val severity = computeSeverity(label, heightFraction, direction, distanceMeters = null)
            val distanceCategory = classifyDistance(heightFraction, distanceMeters = null)

            DetectedHazard(
                className = label,
                confidence = round(box.confidence * 100_000f) / 100_000f,
                bbox = BoundingBox(
                    x1 = round(x1),
                    y1 = round(y1),
                    x2 = round(x2),
                    y2 = round(y2)
                ),
                direction = direction,
                severity = severity,
                distanceMeters = null,
                distanceCategory = distanceCategory,
                heightFraction = heightFraction
            )
        }
    }

    fun classifyDirection(normalizedCenterX: Float): HazardDirection {
        return when {
            normalizedCenterX < 1f / 3f -> HazardDirection.LEFT
            normalizedCenterX >= 2f / 3f -> HazardDirection.RIGHT
            else -> HazardDirection.CENTER
        }
    }

    fun computeSeverity(
        label: String,
        heightFraction: Float,
        direction: HazardDirection,
        distanceMeters: Float?
    ): HazardSeverity {
        val highClass = label in HIGH_RISK_CLASSES
        val near = (distanceMeters != null && distanceMeters < 1.5f) || heightFraction > 0.32f
        val inPath = direction == HazardDirection.CENTER
        return when {
            highClass && near && inPath -> HazardSeverity.HIGH
            inPath || (near && highClass) -> HazardSeverity.MEDIUM
            else -> HazardSeverity.LOW
        }
    }

    fun classifyDistance(heightFraction: Float, distanceMeters: Float?): DistanceCategory {
        return when {
            (distanceMeters != null && distanceMeters < 1.5f) || heightFraction > 0.32f -> DistanceCategory.NEAR
            heightFraction >= 0.14f -> DistanceCategory.MEDIUM
            else -> DistanceCategory.FAR
        }
    }

    fun nms(boxes: List<RawBox>, iouThreshold: Float = 0.45f): List<RawBox> {
        if (boxes.isEmpty()) return emptyList()
        val sorted = boxes.sortedByDescending { it.confidence }.toMutableList()
        val kept = mutableListOf<RawBox>()
        while (sorted.isNotEmpty()) {
            val best = sorted.removeAt(0)
            kept.add(best)
            val iterator = sorted.iterator()
            while (iterator.hasNext()) {
                val candidate = iterator.next()
                if (candidate.classId == best.classId && iou(best, candidate) > iouThreshold) {
                    iterator.remove()
                }
            }
        }
        return kept
    }

    private fun iou(a: RawBox, b: RawBox): Float {
        val xx1 = max(a.x1, b.x1)
        val yy1 = max(a.y1, b.y1)
        val xx2 = min(a.x2, b.x2)
        val yy2 = min(a.y2, b.y2)
        val inter = max(0f, xx2 - xx1) * max(0f, yy2 - yy1)
        val areaA = max(0f, a.x2 - a.x1) * max(0f, a.y2 - a.y1)
        val areaB = max(0f, b.x2 - b.x1) * max(0f, b.y2 - b.y1)
        val union = max(areaA + areaB - inter, 1e-9f)
        return inter / union
    }
}
