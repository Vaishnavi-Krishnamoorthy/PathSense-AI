package com.pathsense.ai.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.pathsense.ai.data.local.SessionPreferences
import java.io.File
import java.io.FileOutputStream

class OnnxModelManager(
    private val context: Context,
    private val preferences: SessionPreferences
) {
    private val modelsDir: File = File(context.filesDir, "models").apply { mkdirs() }
    private val importedModelFile: File = File(modelsDir, "active.onnx")

    fun resolveAssetClasses(): List<String> {
        return try {
            context.assets.open("models/classes.yaml").bufferedReader().use { reader ->
                YoloPostProcessor.parseClassesYaml(reader.readText())
            }
        } catch (_: Exception) {
            YoloPostProcessor.DEFAULT_CLASS_NAMES
        }
    }

    fun hasImportedModel(): Boolean = importedModelFile.isFile && importedModelFile.length() > 0L

    fun hasBundledAssetModel(): Boolean {
        return try {
            val files = context.assets.list("models").orEmpty()
            "best.onnx" in files
        } catch (_: Exception) {
            false
        }
    }

    fun getImportedModelFile(): File? = importedModelFile.takeIf { hasImportedModel() }

    fun getImportedDisplayName(): String = preferences.importedModelLabel ?: "active.onnx"

    fun importOnnxModel(uri: Uri): Result<String> {
        return try {
            val displayName = queryDisplayName(uri) ?: "imported_model.onnx"
            if (!displayName.lowercase().endsWith(".onnx")) {
                return Result.failure(IllegalArgumentException("Please select a .onnx file"))
            }
            val tempFile = File(modelsDir, "importing.onnx.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return Result.failure(IllegalStateException("Could not read selected file"))

            if (tempFile.length() < 64L) {
                tempFile.delete()
                return Result.failure(IllegalArgumentException("Selected ONNX file appears empty"))
            }
            if (importedModelFile.exists()) {
                importedModelFile.delete()
            }
            if (!tempFile.renameTo(importedModelFile)) {
                tempFile.copyTo(importedModelFile, overwrite = true)
                tempFile.delete()
            }
            preferences.importedModelPath = importedModelFile.absolutePath
            preferences.importedModelLabel = displayName
            Result.success(displayName)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun clearImportedModel() {
        if (importedModelFile.exists()) {
            importedModelFile.delete()
        }
        preferences.importedModelPath = null
        preferences.importedModelLabel = null
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }
}
