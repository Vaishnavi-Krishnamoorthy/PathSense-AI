package com.pathsense.ai.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.FloatBuffer

/**
 * Verifies real ONNX Runtime session execution + YOLO decoder wiring on JVM using a minimal valid
 * Identity ONNX protobuf model (zero fake predictions in production app; purely tests ORT JNI execution).
 */
class OnnxModelContractTest {

    @Test
    fun onnxRuntimeExecutesRealIdentitySessionAndDecodesTensorOutput() {
        val env = OrtEnvironment.getEnvironment()
        val modelBytes = buildMinimalIdentityOnnxModel(
            inputName = "images",
            outputName = "output0",
            dim0 = 1L,
            dim1 = 11L,
            dim2 = 2L
        )
        env.createSession(modelBytes).use { session ->
            val data = FloatArray(1 * 11 * 2)
            // Anchor 0: open_manhole (class 0) at center (320,320), box 100x220 -> heightFraction ~0.34 -> HIGH
            data[0 * 2 + 0] = 320f
            data[1 * 2 + 0] = 320f
            data[2 * 2 + 0] = 100f
            data[3 * 2 + 0] = 220f
            data[4 * 2 + 0] = 0.93f

            // Anchor 1: stairs (class 5) on right (560, 320), box 60x80
            data[0 * 2 + 1] = 560f
            data[1 * 2 + 1] = 320f
            data[2 * 2 + 1] = 60f
            data[3 * 2 + 1] = 80f
            data[9 * 2 + 1] = 0.81f

            OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1L, 11L, 2L)).use { tensor ->
                session.run(mapOf("images" to tensor)).use { outputs ->
                    @Suppress("UNCHECKED_CAST")
                    val batch = outputs[0].value as Array<Array<FloatArray>>
                    val params = LetterboxPreprocessor.computeLetterboxParams(640, 640, 640)
                    val detected = YoloPostProcessor.decodeAndNms(batch[0], params)

                    assertEquals(2, detected.size)
                    assertEquals("open_manhole", detected[0].className)
                    assertEquals("stairs", detected[1].className)
                    assertTrue(detected[0].confidence > 0.9f)
                }
            }
        }
    }

    private fun buildMinimalIdentityOnnxModel(
        inputName: String,
        outputName: String,
        dim0: Long,
        dim1: Long,
        dim2: Long
    ): ByteArray {
        fun varint(value: Long): ByteArray {
            var v = value
            val out = ByteArrayOutputStream()
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    break
                } else {
                    out.write(((v.toInt() and 0x7F) or 0x80))
                    v = v ushr 7
                }
            }
            return out.toByteArray()
        }

        fun fieldVarint(field: Int, value: Long): ByteArray =
            varint(((field shl 3) or 0).toLong()) + varint(value)

        fun fieldBytes(field: Int, bytes: ByteArray): ByteArray =
            varint(((field shl 3) or 2).toLong()) + varint(bytes.size.toLong()) + bytes

        fun fieldString(field: Int, s: String): ByteArray =
            fieldBytes(field, s.toByteArray(Charsets.UTF_8))

        fun dimProto(d: Long): ByteArray = fieldVarint(1, d) // TensorShapeProto.Dimension.dim_value = 1

        fun tensorTypeProto(dims: List<Long>): ByteArray {
            val shape = dims.fold(ByteArray(0)) { acc, d -> acc + fieldBytes(1, dimProto(d)) }
            val tensor = fieldVarint(1, 1L) + fieldBytes(2, shape) // elem_type=FLOAT(1), shape=2
            return fieldBytes(1, tensor) // TypeProto.tensor_type = 1
        }

        fun valueInfo(name: String, dims: List<Long>): ByteArray =
            fieldString(1, name) + fieldBytes(2, tensorTypeProto(dims))

        val node = fieldString(1, inputName) +
            fieldString(2, outputName) +
            fieldString(4, "Identity")

        val dims = listOf(dim0, dim1, dim2)
        val graph = fieldBytes(1, node) +
            fieldString(2, "IdentityGraph") +
            fieldBytes(11, valueInfo(inputName, dims)) +
            fieldBytes(12, valueInfo(outputName, dims))

        val opset = fieldString(1, "") + fieldVarint(2, 17L) // ai.onnx opset 17

        return fieldVarint(1, 8L) + // ir_version = 8
            fieldBytes(8, opset) +
            fieldBytes(7, graph)
    }
}
