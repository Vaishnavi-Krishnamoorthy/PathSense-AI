package com.pathsense.ai.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.nio.FloatBuffer
import kotlin.math.min
import kotlin.math.roundToInt

data class LetterboxParams(
    val targetSize: Int,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val resizedWidth: Int,
    val resizedHeight: Int,
    val scale: Float,
    val padLeft: Int,
    val padTop: Int
)

data class PreparedTensor(
    val buffer: FloatBuffer,
    val params: LetterboxParams
)

object LetterboxPreprocessor {

    private const val PAD_VALUE = 114

    fun computeLetterboxParams(
        srcWidth: Int,
        srcHeight: Int,
        targetSize: Int = 640
    ): LetterboxParams {
        require(srcWidth > 0 && srcHeight > 0 && targetSize > 0) {
            "Image and target dimensions must be positive"
        }
        val scale = min(targetSize.toFloat() / srcHeight, targetSize.toFloat() / srcWidth)
        val resizedWidth = (srcWidth * scale).roundToInt().coerceAtLeast(1)
        val resizedHeight = (srcHeight * scale).roundToInt().coerceAtLeast(1)
        val px = (targetSize - resizedWidth) / 2.0
        val py = (targetSize - resizedHeight) / 2.0
        val padLeft = (px - 0.1).roundToInt().coerceAtLeast(0)
        val padTop = (py - 0.1).roundToInt().coerceAtLeast(0)
        return LetterboxParams(
            targetSize = targetSize,
            sourceWidth = srcWidth,
            sourceHeight = srcHeight,
            resizedWidth = resizedWidth,
            resizedHeight = resizedHeight,
            scale = scale,
            padLeft = padLeft,
            padTop = padTop
        )
    }

    /**
     * Converts ARGB packed pixels into planar RGB float array `[1, 3, height, width]` scaled to `[0, 1]`.
     */
    fun pixelsToNchwFloatArray(argbPixels: IntArray, width: Int, height: Int): FloatArray {
        val planeSize = width * height
        require(argbPixels.size >= planeSize) { "Pixel array smaller than $width x $height" }
        val output = FloatArray(3 * planeSize)
        val inv255 = 1.0f / 255.0f
        for (i in 0 until planeSize) {
            val pixel = argbPixels[i]
            output[i] = ((pixel shr 16) and 0xFF) * inv255
            output[planeSize + i] = ((pixel shr 8) and 0xFF) * inv255
            output[2 * planeSize + i] = (pixel and 0xFF) * inv255
        }
        return output
    }

    fun bitmapToNchwBuffer(bitmap: Bitmap, targetSize: Int = 640): PreparedTensor {
        val params = computeLetterboxParams(bitmap.width, bitmap.height, targetSize)
        val letterboxed = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(letterboxed)
        canvas.drawColor(Color.rgb(PAD_VALUE, PAD_VALUE, PAD_VALUE))
        val srcRect = Rect(0, 0, bitmap.width, bitmap.height)
        val dstRect = Rect(
            params.padLeft,
            params.padTop,
            params.padLeft + params.resizedWidth,
            params.padTop + params.resizedHeight
        )
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, srcRect, dstRect, paint)

        val pixels = IntArray(targetSize * targetSize)
        letterboxed.getPixels(pixels, 0, targetSize, 0, 0, targetSize, targetSize)
        letterboxed.recycle()

        val planar = pixelsToNchwFloatArray(pixels, targetSize, targetSize)
        val buffer = FloatBuffer.wrap(planar)
        return PreparedTensor(buffer = buffer, params = params)
    }
}
