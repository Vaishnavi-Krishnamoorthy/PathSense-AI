package com.pathsense.ai.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.pathsense.ai.ai.OnnxHazardDetector
import com.pathsense.ai.data.model.DetectionFrameResult
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class HazardImageAnalyzer(
    private val detector: OnnxHazardDetector,
    private val confidenceProvider: () -> Float,
    private val minIntervalMs: Long = 220L,
    private val onResult: (DetectionFrameResult?) -> Unit
) : ImageAnalysis.Analyzer {

    private val lastAnalyzedMs = AtomicLong(0L)
    private val isProcessing = AtomicBoolean(false)

    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastAnalyzedMs.get() < minIntervalMs || !isProcessing.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }

        try {
            lastAnalyzedMs.set(now)
            val uprightBitmap = imageProxyToUprightBitmap(imageProxy)
            try {
                val result = detector.detectFrame(
                    bitmap = uprightBitmap,
                    confidenceThreshold = confidenceProvider()
                )
                onResult(result)
            } finally {
                uprightBitmap.recycle()
            }
        } catch (_: Exception) {
            onResult(null)
        } finally {
            isProcessing.set(false)
            imageProxy.close()
        }
    }

    private fun imageProxyToUprightBitmap(imageProxy: ImageProxy): Bitmap {
        val baseBitmap = imageProxy.toBitmap()
        val rotation = imageProxy.imageInfo.rotationDegrees
        if (rotation == 0) {
            return baseBitmap
        }
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(
            baseBitmap,
            0,
            0,
            baseBitmap.width,
            baseBitmap.height,
            matrix,
            true
        )
        if (rotated != baseBitmap) {
            baseBitmap.recycle()
        }
        return rotated
    }
}
