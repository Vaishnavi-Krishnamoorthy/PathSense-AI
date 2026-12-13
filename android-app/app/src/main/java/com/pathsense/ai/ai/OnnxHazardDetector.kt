package com.pathsense.ai.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import com.pathsense.ai.data.model.DetectionFrameResult
import com.pathsense.ai.data.model.ImageDimensions
import com.pathsense.ai.data.model.ModelState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicLong

class OnnxHazardDetector(
    private val context: Context,
    private val modelManager: OnnxModelManager
) {
    private val lock = Any()
    private val ortEnv: OrtEnvironment = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private var inputName: String? = null
    private var inputSize: Int = DEFAULT_INPUT_SIZE
    private var classNames: Map<Int, String> = emptyMap()
    private val frameCounter = AtomicLong(0L)

    private val _modelState = MutableStateFlow<ModelState>(ModelState.Uninitialized)
    val modelState: StateFlow<ModelState> = _modelState.asStateFlow()

    fun loadModel(useNnapi: Boolean = false) {
        synchronized(lock) {
            closeSessionLocked()

            val fallbackClasses = modelManager.resolveAssetClasses()
            val importedFile = modelManager.getImportedModelFile()
            val hasAsset = modelManager.hasBundledAssetModel()

            if (importedFile == null && !hasAsset) {
                _modelState.value = ModelState.Missing(
                    "ONNX model not found. Place Member 1's best.onnx in assets/models/ or import a .onnx file in Settings."
                )
                return
            }

            try {
                val modelBytes = if (importedFile != null) {
                    importedFile.readBytes()
                } else {
                    readAssetBytes("models/best.onnx")
                }
                val sourceLabel = if (importedFile != null) {
                    "Imported: ${modelManager.getImportedDisplayName()}"
                } else {
                    "Bundled: assets/models/best.onnx"
                }

                val (createdSession, nnapiActive) = createSession(modelBytes, useNnapi)
                val firstInput = createdSession.inputInfo.entries.firstOrNull()
                    ?: throw IllegalStateException("ONNX model exposes no input tensor")

                val tensorInfo = firstInput.value.info as? TensorInfo
                val shape = tensorInfo?.shape
                val resolvedSize = if (shape != null && shape.size == 4 && shape[2] > 0 && shape[3] > 0) {
                    shape[2].toInt()
                } else {
                    DEFAULT_INPUT_SIZE
                }

                val metaNames = try {
                    val custom = createdSession.metadata.customMetadata
                    YoloPostProcessor.parseNamesMetadata(custom["names"])
                } catch (_: Exception) {
                    emptyMap()
                }

                val resolvedClasses = if (metaNames.isNotEmpty()) {
                    metaNames
                } else {
                    fallbackClasses.withIndex().associate { it.index to it.value }
                }

                session = createdSession
                inputName = firstInput.key
                inputSize = resolvedSize
                classNames = resolvedClasses

                _modelState.value = ModelState.Loaded(
                    sourceLabel = sourceLabel,
                    inputSize = resolvedSize,
                    classNames = resolvedClasses.entries.sortedBy { it.key }.map { it.value },
                    usingNnapi = nnapiActive
                )
            } catch (e: Exception) {
                closeSessionLocked()
                _modelState.value = ModelState.Error(
                    "Failed to initialize ONNX model: ${e.localizedMessage ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    /**
     * Runs real ONNX Runtime Mobile inference on an upright RGB bitmap.
     * Never produces synthetic/fake predictions when no model is loaded.
     */
    fun detectFrame(
        bitmap: Bitmap,
        confidenceThreshold: Float = 0.35f,
        iouThreshold: Float = 0.45f
    ): DetectionFrameResult? {
        synchronized(lock) {
            val activeSession = session ?: return null
            val activeInput = inputName ?: return null
            val startedNs = System.nanoTime()

            val prepared = LetterboxPreprocessor.bitmapToNchwBuffer(bitmap, inputSize)
            val tensorShape = longArrayOf(1L, 3L, inputSize.toLong(), inputSize.toLong())

            OnnxTensor.createTensor(ortEnv, prepared.buffer, tensorShape).use { inputTensor ->
                activeSession.run(mapOf(activeInput to inputTensor)).use { outputs ->
                    val rawValue = outputs[0].value
                    val matrix = extractMatrix2D(rawValue) ?: return null
                    val detections = YoloPostProcessor.decodeAndNms(
                        matrix = matrix,
                        params = prepared.params,
                        classNames = classNames,
                        confidenceThreshold = confidenceThreshold,
                        iouThreshold = iouThreshold
                    )
                    val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000.0 * 100.0).toLong() / 100.0
                    return DetectionFrameResult(
                        frameId = frameCounter.incrementAndGet().toString(),
                        image = ImageDimensions(width = bitmap.width, height = bitmap.height),
                        inferenceMs = elapsedMs,
                        objects = detections
                    )
                }
            }
        }
    }

    fun close() {
        synchronized(lock) {
            closeSessionLocked()
        }
    }

    private fun closeSessionLocked() {
        try {
            session?.close()
        } catch (_: Exception) {
            // Ignore close failure.
        } finally {
            session = null
            inputName = null
        }
    }

    private fun createSession(modelBytes: ByteArray, requestNnapi: Boolean): Pair<OrtSession, Boolean> {
        if (requestNnapi) {
            try {
                val opts = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setIntraOpNumThreads(2)
                    addNnapi()
                }
                return ortEnv.createSession(modelBytes, opts) to true
            } catch (_: Exception) {
                // Fall back to CPU execution provider per ANDROID.md guidance.
            }
        }
        val cpuOpts = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(4)
        }
        return ortEnv.createSession(modelBytes, cpuOpts) to false
    }

    private fun readAssetBytes(assetPath: String): ByteArray {
        return context.assets.open(assetPath).use { input ->
            val buffer = ByteArrayOutputStream()
            input.copyTo(buffer)
            buffer.toByteArray()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun extractMatrix2D(rawOutput: Any?): Array<FloatArray>? {
        return when (rawOutput) {
            is Array<*> -> {
                val first = rawOutput.firstOrNull() ?: return null
                when (first) {
                    is FloatArray -> rawOutput as Array<FloatArray>
                    is Array<*> -> first as? Array<FloatArray>
                    else -> null
                }
            }
            else -> null
        }
    }

    companion object {
        const val DEFAULT_INPUT_SIZE = 640
    }
}
