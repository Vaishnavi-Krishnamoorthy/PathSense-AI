package com.pathsense.ai.ai

import com.pathsense.ai.data.model.DetectionFrameResult
import com.pathsense.ai.data.model.HazardDirection
import com.pathsense.ai.data.model.HazardSeverity
import com.pathsense.ai.data.model.ImageDimensions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YoloPostProcessorTest {

    @Test
    fun parseClassesYaml_preservesMember1SevenClassOrder() {
        val yaml = """
            names:
              0: open_manhole
              1: pothole
              2: broken_pavement
              3: parked_motorcycle
              4: construction_barrier
              5: stairs
              6: other_sidewalk_obstacle
        """.trimIndent()
        val parsed = YoloPostProcessor.parseClassesYaml(yaml)
        assertEquals(YoloPostProcessor.DEFAULT_CLASS_NAMES, parsed)
    }

    @Test
    fun parseNamesMetadata_parsesUltralyticsPythonDictString() {
        val meta = "{0: 'open_manhole', 1: 'pothole', 3: 'parked_motorcycle'}"
        val map = YoloPostProcessor.parseNamesMetadata(meta)
        assertEquals("open_manhole", map[0])
        assertEquals("pothole", map[1])
        assertEquals("parked_motorcycle", map[3])
    }

    @Test
    fun decodeAndNms_handlesTransposedUltralyticsShape_unletterboxesAndRunsClassNms() {
        // Original frame 1280x720 -> scale 0.5, padLeft=0, padTop=140
        val params = LetterboxPreprocessor.computeLetterboxParams(1280, 720, 640)

        // Transposed layout [4 + 7 = 11][3 anchors]
        val matrix = Array(11) { FloatArray(3) }

        // Anchor 0: high-confidence pothole (class 1) centered in frame (x=320, y=320 -> orig x=640, y=360), size 120x150 -> orig h=300 (heightFraction=300/720=0.416 > 0.32 -> HIGH!)
        matrix[0][0] = 320f
        matrix[1][0] = 320f
        matrix[2][0] = 120f
        matrix[3][0] = 150f
        matrix[4 + 1][0] = 0.91f

        // Anchor 1: overlapping lower-confidence pothole suppressed by class-wise NMS
        matrix[0][1] = 322f
        matrix[1][1] = 321f
        matrix[2][1] = 118f
        matrix[3][1] = 148f
        matrix[4 + 1][1] = 0.62f

        // Anchor 2: parked_motorcycle (class 3) on the right third (x=540 -> orig x=1080/1280=0.84 -> RIGHT)
        matrix[0][2] = 540f
        matrix[1][2] = 320f
        matrix[2][2] = 80f
        matrix[3][2] = 90f
        matrix[4 + 3][2] = 0.78f

        val detections = YoloPostProcessor.decodeAndNms(
            matrix = matrix,
            params = params,
            confidenceThreshold = 0.35f,
            iouThreshold = 0.45f
        )

        assertEquals(2, detections.size)
        val pothole = detections[0]
        assertEquals("pothole", pothole.className)
        assertEquals(HazardDirection.CENTER, pothole.direction)
        assertEquals(HazardSeverity.HIGH, pothole.severity)
        assertEquals(520f, pothole.bbox.x1, 1f)
        assertEquals(210f, pothole.bbox.y1, 1f)
        assertEquals(760f, pothole.bbox.x2, 1f)
        assertEquals(510f, pothole.bbox.y2, 1f)

        val moto = detections[1]
        assertEquals("parked_motorcycle", moto.className)
        assertEquals(HazardDirection.RIGHT, moto.direction)
        assertEquals(HazardSeverity.LOW, moto.severity)
    }

    @Test
    fun detectionFrameResult_serializesExactMember1ContractJson() {
        val params = LetterboxPreprocessor.computeLetterboxParams(640, 640, 640)
        val matrix = Array(11) { FloatArray(1) }
        matrix[0][0] = 100f
        matrix[1][0] = 320f
        matrix[2][0] = 80f
        matrix[3][0] = 100f
        matrix[4 + 4][0] = 0.88f // construction_barrier on left

        val objects = YoloPostProcessor.decodeAndNms(matrix, params)
        val result = DetectionFrameResult(
            frameId = "42",
            image = ImageDimensions(640, 640),
            inferenceMs = 14.5,
            objects = objects
        )
        val json = result.toContractJson()
        assertTrue(json.contains("\"schema_version\":\"1.0\""))
        assertTrue(json.contains("\"class_name\":\"construction_barrier\""))
        assertTrue(json.contains("\"direction\":\"left\""))
        assertTrue(json.contains("\"distance_m\":null"))
    }

    @Test
    fun decodeAndNms_handlesNonTransposedAnchorsFirstShape() {
        val params = LetterboxPreprocessor.computeLetterboxParams(640, 640, 640)
        // [2 anchors][11 features]
        val matrix = Array(2) { FloatArray(11) }
        matrix[0][0] = 320f
        matrix[0][1] = 320f
        matrix[0][2] = 120f
        matrix[0][3] = 240f
        matrix[0][4 + 0] = 0.94f // open_manhole ahead

        val detections = YoloPostProcessor.decodeAndNms(matrix, params)
        assertEquals(1, detections.size)
        assertEquals("open_manhole", detections[0].className)
        assertEquals(HazardDirection.CENTER, detections[0].direction)
        assertEquals(HazardSeverity.HIGH, detections[0].severity)
    }
}
