package com.pathsense.ai.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.pathsense.ai.ai.HazardSpeechFormatter
import com.pathsense.ai.data.model.DetectedHazard
import com.pathsense.ai.data.model.HazardSeverity
import com.pathsense.ai.ui.theme.PathSenseColors
import kotlin.math.max

/**
 * Draws bounding boxes aligned with CameraX PreviewView `FILL_CENTER` scaling,
 * plus subtle left / center / right directional third guide lines.
 */
@Composable
fun DetectionOverlay(
    detections: List<DetectedHazard>,
    sourceWidth: Int,
    sourceHeight: Int,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val canvasW = size.width
        val canvasH = size.height

        // Left / Center / Right third guidelines matching Member 1's direction split
        val guideColor = Color.White.copy(alpha = 0.25f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)
        drawLine(
            color = guideColor,
            start = Offset(canvasW / 3f, 0f),
            end = Offset(canvasW / 3f, canvasH),
            strokeWidth = 2f,
            pathEffect = dash
        )
        drawLine(
            color = guideColor,
            start = Offset(2f * canvasW / 3f, 0f),
            end = Offset(2f * canvasW / 3f, canvasH),
            strokeWidth = 2f,
            pathEffect = dash
        )

        if (sourceWidth <= 0 || sourceHeight <= 0 || detections.isEmpty()) return@Canvas

        // PreviewView FILL_CENTER transformation
        val scale = max(canvasW / sourceWidth.toFloat(), canvasH / sourceHeight.toFloat())
        val scaledW = sourceWidth * scale
        val scaledH = sourceHeight * scale
        val offsetX = (canvasW - scaledW) / 2f
        val offsetY = (canvasH - scaledH) / 2f

        for (hazard in detections) {
            val boxColor = when (hazard.severity) {
                HazardSeverity.CRITICAL, HazardSeverity.HIGH -> PathSenseColors.DangerRed
                HazardSeverity.MEDIUM -> PathSenseColors.AmberPrimary
                HazardSeverity.LOW -> PathSenseColors.CyanAccent
            }

            val left = (hazard.bbox.x1 * scale + offsetX).coerceIn(0f, canvasW)
            val top = (hazard.bbox.y1 * scale + offsetY).coerceIn(0f, canvasH)
            val right = (hazard.bbox.x2 * scale + offsetX).coerceIn(0f, canvasW)
            val bottom = (hazard.bbox.y2 * scale + offsetY).coerceIn(0f, canvasH)
            val boxW = (right - left).coerceAtLeast(1f)
            val boxH = (bottom - top).coerceAtLeast(1f)

            drawRect(
                color = boxColor,
                topLeft = Offset(left, top),
                size = Size(boxW, boxH),
                style = Stroke(width = 6f)
            )

            val confPct = (hazard.confidence * 100).toInt()
            val label = "${HazardSpeechFormatter.formatReadableClass(hazard.className)} $confPct% (${hazard.direction.wireValue})"
            val textLayout = textMeasurer.measure(
                text = label,
                style = TextStyle(
                    color = Color.Black,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            )

            val padH = 10f
            val padV = 6f
            val tagW = (textLayout.size.width + padH * 2).coerceAtMost(canvasW - left)
            val tagH = textLayout.size.height + padV * 2
            val tagTop = if (top >= tagH + 4f) top - tagH - 4f else top

            drawRect(
                color = boxColor,
                topLeft = Offset(left, tagTop),
                size = Size(tagW, tagH)
            )
            drawText(
                textLayoutResult = textLayout,
                topLeft = Offset(left + padH, tagTop + padV)
            )
        }
    }
}
