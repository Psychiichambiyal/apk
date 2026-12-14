package com.englishtutor.offline.llm

import android.content.Context
import android.net.Uri
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class PracticeScenario(
    val title: String,
    val openingLine: String,
    val systemInstruction: String
) {
    DAILY_LIFE(
        title = "Daily Life",
        openingLine = "Hi there! How is your day going so far?",
        systemInstruction = "Talk about everyday routines, family, hobbies, and weather."
    ),
    COFFEE_FOOD(
        title = "Ordering Food",
        openingLine = "Welcome to the cafe! What would you like to order today?",
        systemInstruction = "Roleplay as a friendly cafe worker taking a simple food and drink order."
    ),
    TRAVEL(
        title = "Travel & Directions",
        openingLine = "Hello! Are you visiting a new place, or planning a trip?",
        systemInstruction = "Help the learner practice asking for directions, hotels, and tickets."
    ),
    INTERVIEW(
        title = "Simple Interview",
        openingLine = "Nice to meet you! Can you tell me a little bit about yourself?",
        systemInstruction = "Roleplay a very friendly, easy job interview with simple questions."
    )
}

data class ChatTurn(
    val isUser: Boolean,
    val text: String
)

/**
 * Runs an offline quantized LLM (.task or .bin) on-device using MediaPipe GenAI.
 * Zero network calls, zero API cost.
 */
class LocalLlmTutor(private val context: Context) {

    companion object {
        private const val LLM_DIR = "models/llm"
    }

    private var llmInference: LlmInference? = null

    fun getInstalledModelFile(): File? {
        val dir = File(context.filesDir, LLM_DIR)
        if (!dir.exists()) return null
        return dir.listFiles()?.firstOrNull {
            it.isFile && (it.name.endsWith(".task") || it.name.endsWith(".bin"))
        }
    }

    suspend fun importModelFromUri(
        uri: Uri,
        fileName: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, LLM_DIR).apply { mkdirs() }
            // Remove previous model to save phone storage
            dir.listFiles()?.forEach { it.delete() }

            val safeName = if (fileName.endsWith(".task") || fileName.endsWith(".bin")) {
                fileName
            } else {
                "$fileName.task"
            }
            val dest = File(dir, safeName)

            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            val totalSize = pfd?.statSize?.takeIf { it > 0 } ?: -1L
            pfd?.close()

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (totalSize > 0) {
                            onProgress((copied.toFloat() / totalSize).coerceIn(0f, 1f))
                        }
                    }
                }
            } ?: error("Cannot read selected file")

            onProgress(1f)
            dest
        }
    }

    suspend fun loadModel(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (llmInference != null) return@runCatching
            val modelFile = getInstalledModelFile()
                ?: error("No .task or .bin model found in ${File(context.filesDir, LLM_DIR).absolutePath}")

            val options = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(modelFile.absolutePath)
                .setMaxTokens(256)
                .build()

            llmInference = LlmInference.createFromOptions(context, options)
        }
    }

    suspend fun generateReply(
        scenario: PracticeScenario,
        history: List<ChatTurn>,
        userSpeech: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val engine = llmInference ?: error("LLM is not loaded")
            val prompt = buildPrompt(scenario, history, userSpeech)
            val raw = engine.generateResponse(prompt).orEmpty()
            cleanForSpeech(raw)
        }
    }

    fun release() {
        llmInference?.close()
        llmInference = null
    }

    private fun buildPrompt(
        scenario: PracticeScenario,
        history: List<ChatTurn>,
        userSpeech: String
    ): String {
        val recent = history.takeLast(6).joinToString("\n") { turn ->
            if (turn.isUser) "Learner: ${turn.text}" else "Tutor: ${turn.text}"
        }

        return buildString {
            appendLine("You are a warm, patient English speaking tutor for a beginner (A1-A2 level).")
            appendLine("Scenario: ${scenario.systemInstruction}")
            appendLine("Rules:")
            appendLine("1. Understand what the learner means even if their grammar or words are broken.")
            appendLine("2. Reply in 1 to 2 very simple, short sentences, then ask 1 easy question.")
            appendLine("3. If they made a clear mistake, gently repeat the correct phrase naturally without lecturing.")
            appendLine("4. Plain spoken English only. Never use bullet points, asterisks, or emojis.")
            appendLine()
            if (recent.isNotBlank()) {
                appendLine(recent)
            }
            appendLine("Learner: $userSpeech")
            append("Tutor:")
        }
    }

    private fun cleanForSpeech(raw: String): String {
        return raw
            .replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "I heard you! Could you say that one more time?" }
    }
}
