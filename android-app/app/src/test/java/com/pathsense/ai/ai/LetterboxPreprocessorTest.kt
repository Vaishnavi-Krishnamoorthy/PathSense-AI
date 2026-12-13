package com.pathsense.ai.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class LetterboxPreprocessorTest {

    @Test
    fun computeLetterboxParams_matchesMember1PythonFormulaForLandscape() {
        // 1280x720 -> scale = min(640/720, 640/1280) = 0.5 -> nw=640, nh=360, px=0, py=140 -> padLeft=0, padTop=140
        val params = LetterboxPreprocessor.computeLetterboxParams(
            srcWidth = 1280,
            srcHeight = 720,
            targetSize = 640
        )
        assertEquals(0.5f, params.scale, 1e-5f)
        assertEquals(640, params.resizedWidth)
        assertEquals(360, params.resizedHeight)
        assertEquals(0, params.padLeft)
        assertEquals(140, params.padTop)
    }

    @Test
    fun computeLetterboxParams_matchesMember1PythonFormulaForPortrait() {
        // 480x640 -> scale = 1.0 -> nw=480, nh=640, px=80 -> padLeft=80, padTop=0
        val params = LetterboxPreprocessor.computeLetterboxParams(
            srcWidth = 480,
            srcHeight = 640,
            targetSize = 640
        )
        assertEquals(1.0f, params.scale, 1e-5f)
        assertEquals(480, params.resizedWidth)
        assertEquals(640, params.resizedHeight)
        assertEquals(80, params.padLeft)
        assertEquals(0, params.padTop)
    }

    @Test
    fun pixelsToNchwFloatArray_producesPlanarRgbNormalizedToUnitInterval() {
        // Pixel 0: pure red (255, 0, 0), Pixel 1: pad gray (114, 114, 114), Pixel 2: green (0, 255, 0), Pixel 3: blue (0, 0, 255)
        val pixels = intArrayOf(
            0xFFFF0000.toInt(),
            0xFF727272.toInt(),
            0xFF00FF00.toInt(),
            0xFF0000FF.toInt()
        )
        val nchw = LetterboxPreprocessor.pixelsToNchwFloatArray(pixels, width = 2, height = 2)
        assertEquals(12, nchw.size)

        // R plane (indices 0..3)
        assertEquals(1.0f, nchw[0], 1e-5f)
        assertEquals(114f / 255f, nchw[1], 1e-5f)
        assertEquals(0.0f, nchw[2], 1e-5f)
        assertEquals(0.0f, nchw[3], 1e-5f)

        // G plane (indices 4..7)
        assertEquals(0.0f, nchw[4], 1e-5f)
        assertEquals(114f / 255f, nchw[5], 1e-5f)
        assertEquals(1.0f, nchw[6], 1e-5f)
        assertEquals(0.0f, nchw[7], 1e-5f)

        // B plane (indices 8..11)
        assertEquals(0.0f, nchw[8], 1e-5f)
        assertEquals(114f / 255f, nchw[9], 1e-5f)
        assertEquals(0.0f, nchw[10], 1e-5f)
        assertEquals(1.0f, nchw[11], 1e-5f)
    }
}
