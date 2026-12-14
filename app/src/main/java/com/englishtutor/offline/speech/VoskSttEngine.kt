package com.englishtutor.offline.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * 100% offline Speech-to-Text powered by Vosk.
 * Consumes 16 kHz mono PCM frames directly from AudioCaptureEngine so there is
 * zero microphone handoff delay during barge-in.
 */
class VoskSttEngine(private val context: Context) {

    companion object {
        const val VOSK_MODEL_URL =
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        private const val MODEL_DIR_NAME = "vosk-en"
    }

    private var model: Model? = null
    private var recognizer: Recognizer? = null

    fun isModelDownloaded(): Boolean {
        val dir = File(context.filesDir, "models/$MODEL_DIR_NAME")
        return dir.exists() && (dir.listFiles()?.isNotEmpty() == true)
    }

    suspend fun loadModel(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (model != null) return@runCatching
            val dir = File(context.filesDir, "models/$MODEL_DIR_NAME")
            require(dir.exists()) { "Vosk English model not found at ${dir.absolutePath}" }
            val loaded = Model(dir.absolutePath)
            model = loaded
            recognizer = Recognizer(loaded, 16_000.0f)
        }
    }

    suspend fun downloadDefaultModel(
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val modelsRoot = File(context.filesDir, "models").apply { mkdirs() }
            val targetDir = File(modelsRoot, MODEL_DIR_NAME)
            val tempZip = File(context.cacheDir, "vosk-en.zip")

            val client = OkHttpClient()
            val request = Request.Builder().url(VOSK_MODEL_URL).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Failed to download Vosk model: HTTP ${response.code}")
                }
                val body = response.body ?: error("Empty response body")
                val totalBytes = body.contentLength().coerceAtLeast(1L)
                var downloaded = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempZip).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress((downloaded.toFloat() / totalBytes).coerceIn(0f, 0.9f))
                        }
                    }
                }
            }

            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.mkdirs()

            // Unzip while stripping top-level folder inside the archive
            ZipInputStream(tempZip.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val cleanName = entry.name.substringAfter("/", entry.name)
                    if (cleanName.isNotBlank()) {
                        val outFile = File(targetDir, cleanName)
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                zis.copyTo(fos)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            tempZip.delete()
            onProgress(1.0f)
        }
    }

    fun resetUtterance() {
        recognizer?.reset()
    }

    /**
     * Feeds a PCM frame to Vosk.
     * Returns Pair(isFinal, text) when a non-empty partial or final transcript is available.
     */
    fun acceptAudio(samples: ShortArray): Pair<Boolean, String>? {
        val rec = recognizer ?: return null
        val isFinal = rec.acceptWaveForm(samples, samples.size)
        return if (isFinal) {
            val text = parseJsonField(rec.result, "text")
            if (text.isNotBlank()) true to text else null
        } else {
            val partial = parseJsonField(rec.partialResult, "partial")
            if (partial.isNotBlank()) false to partial else null
        }
    }

    fun finishUtterance(): String {
        val rec = recognizer ?: return ""
        val text = parseJsonField(rec.finalResult, "text")
        rec.reset()
        return text
    }

    fun release() {
        recognizer?.close()
        recognizer = null
        model?.close()
        model = null
    }

    private fun parseJsonField(json: String?, key: String): String {
        if (json.isNullOrBlank()) return ""
        return try {
            JSONObject(json).optString(key, "").trim()
        } catch (_: Exception) {
            ""
        }
    }
}
