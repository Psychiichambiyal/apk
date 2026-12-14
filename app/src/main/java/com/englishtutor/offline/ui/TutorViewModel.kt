package com.englishtutor.offline.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.englishtutor.offline.audio.AudioCaptureEngine
import com.englishtutor.offline.llm.ChatTurn
import com.englishtutor.offline.llm.LocalLlmTutor
import com.englishtutor.offline.llm.PracticeScenario
import com.englishtutor.offline.speech.TtsSpeaker
import com.englishtutor.offline.speech.VoskSttEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VoiceState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

data class TutorUiState(
    val isSetupComplete: Boolean = false,
    val isVoskReady: Boolean = false,
    val voskDownloadProgress: Float? = null,
    val llmFileName: String? = null,
    val llmImportProgress: Float? = null,
    val isLoadingModels: Boolean = false,
    val isTtsReady: Boolean = false,
    val voiceState: VoiceState = VoiceState.IDLE,
    val micAmplitude: Float = 0f,
    val livePartialText: String = "",
    val autoBargeIn: Boolean = true,
    val speechRate: Float = 0.85f,
    val scenario: PracticeScenario = PracticeScenario.DAILY_LIFE,
    val messages: List<ChatTurn> = emptyList(),
    val statusMessage: String? = null
)

class TutorViewModel(application: Application) : AndroidViewModel(application) {

    private val sttEngine = VoskSttEngine(application)
    private val llmTutor = LocalLlmTutor(application)
    private val _uiState = MutableStateFlow(TutorUiState())
    val uiState: StateFlow<TutorUiState> = _uiState.asStateFlow()

    private val ttsSpeaker = TtsSpeaker(application) { ready ->
        _uiState.update { it.copy(isTtsReady = ready) }
    }

    private val audioEngine = AudioCaptureEngine(
        scope = viewModelScope,
        onPcmFrame = { samples -> handlePcmFrame(samples) },
        onBargeIn = { handleBargeIn() },
        onAmplitude = { amp -> _uiState.update { it.copy(micAmplitude = amp) } }
    )

    private var llmJob: Job? = null

    init {
        refreshSetupStatus()
    }

    fun refreshSetupStatus() {
        val voskReady = sttEngine.isModelDownloaded()
        val llmFile = llmTutor.getInstalledModelFile()
        _uiState.update {
            it.copy(
                isVoskReady = voskReady,
                llmFileName = llmFile?.name,
                isSetupComplete = voskReady && llmFile != null
            )
        }
    }

    fun downloadVoskModel() {
        if (_uiState.value.voskDownloadProgress != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(voskDownloadProgress = 0f, statusMessage = null) }
            val result = sttEngine.downloadDefaultModel { progress ->
                _uiState.update { it.copy(voskDownloadProgress = progress) }
            }
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        voskDownloadProgress = null,
                        isVoskReady = true,
                        statusMessage = "Offline speech model ready."
                    )
                }
                refreshSetupStatus()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        voskDownloadProgress = null,
                        statusMessage = "Speech download failed: ${err.message}"
                    )
                }
            }
        }
    }

    fun importLlmModel(uri: Uri) {
        val name = queryFileName(uri) ?: "gemma-model.task"
        viewModelScope.launch {
            _uiState.update { it.copy(llmImportProgress = 0f, statusMessage = null) }
            val result = llmTutor.importModelFromUri(uri, name) { progress ->
                _uiState.update { it.copy(llmImportProgress = progress) }
            }
            result.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        llmImportProgress = null,
                        llmFileName = file.name,
                        statusMessage = "Loaded ${file.name}"
                    )
                }
                refreshSetupStatus()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        llmImportProgress = null,
                        statusMessage = "Could not import model: ${err.message}"
                    )
                }
            }
        }
    }

    fun initializeAndStartSession() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingModels = true, statusMessage = null) }
            val sttRes = sttEngine.loadModel()
            if (sttRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoadingModels = false,
                        statusMessage = "Speech engine error: ${sttRes.exceptionOrNull()?.message}"
                    )
                }
                return@launch
            }

            val llmRes = llmTutor.loadModel()
            if (llmRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoadingModels = false,
                        statusMessage = "AI model error: ${llmRes.exceptionOrNull()?.message}"
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isLoadingModels = false, isSetupComplete = true) }
            startConversation()
        }
    }

    fun startConversation() {
        audioEngine.autoBargeInEnabled = _uiState.value.autoBargeIn
        audioEngine.start()

        val opening = _uiState.value.scenario.openingLine
        if (_uiState.value.messages.isEmpty()) {
            _uiState.update { it.copy(messages = listOf(ChatTurn(isUser = false, text = opening))) }
            speakTutorReply(opening)
        } else {
            beginListening()
        }
    }

    fun stopConversation() {
        llmJob?.cancel()
        ttsSpeaker.stopImmediately()
        audioEngine.isAiSpeaking = false
        audioEngine.isForwardingToStt = false
        audioEngine.stop()
        _uiState.update {
            it.copy(
                voiceState = VoiceState.IDLE,
                livePartialText = "",
                micAmplitude = 0f
            )
        }
    }

    fun toggleAutoBargeIn(enabled: Boolean) {
        audioEngine.autoBargeInEnabled = enabled
        _uiState.update { it.copy(autoBargeIn = enabled) }
    }

    fun setSpeechRate(rate: Float) {
        _uiState.update { it.copy(speechRate = rate) }
    }

    fun selectScenario(scenario: PracticeScenario) {
        val wasActive = _uiState.value.voiceState != VoiceState.IDLE
        stopConversation()
        _uiState.update {
            it.copy(
                scenario = scenario,
                messages = emptyList(),
                livePartialText = ""
            )
        }
        if (wasActive) {
            startConversation()
        }
    }

    fun manualInterruptOrFinish() {
        when (_uiState.value.voiceState) {
            VoiceState.SPEAKING -> handleBargeIn()
            VoiceState.LISTENING -> {
                val text = sttEngine.finishUtterance()
                if (text.isNotBlank()) {
                    onUserUtteranceComplete(text)
                }
            }
            VoiceState.IDLE -> startConversation()
            VoiceState.THINKING -> Unit
        }
    }

    private fun beginListening() {
        sttEngine.resetUtterance()
        audioEngine.isAiSpeaking = false
        audioEngine.isForwardingToStt = true
        _uiState.update {
            it.copy(
                voiceState = VoiceState.LISTENING,
                livePartialText = ""
            )
        }
    }

    private fun handleBargeIn() {
        ttsSpeaker.stopImmediately()
        llmJob?.cancel()
        sttEngine.resetUtterance()
        _uiState.update {
            it.copy(
                voiceState = VoiceState.LISTENING,
                livePartialText = ""
            )
        }
    }

    private fun handlePcmFrame(samples: ShortArray) {
        if (_uiState.value.voiceState != VoiceState.LISTENING) return
        val result = sttEngine.acceptAudio(samples) ?: return
        val (isFinal, text) = result
        if (isFinal) {
            onUserUtteranceComplete(text)
        } else {
            _uiState.update { it.copy(livePartialText = text) }
        }
    }

    private fun onUserUtteranceComplete(userText: String) {
        audioEngine.isForwardingToStt = false
        val historySnapshot = _uiState.value.messages
        val updatedMessages = historySnapshot + ChatTurn(isUser = true, text = userText)

        _uiState.update {
            it.copy(
                voiceState = VoiceState.THINKING,
                livePartialText = "",
                messages = updatedMessages
            )
        }

        llmJob?.cancel()
        llmJob = viewModelScope.launch(Dispatchers.Default) {
            val replyRes = llmTutor.generateReply(
                scenario = _uiState.value.scenario,
                history = historySnapshot,
                userSpeech = userText
            )
            replyRes.onSuccess { reply ->
                _uiState.update {
                    it.copy(messages = it.messages + ChatTurn(isUser = false, text = reply))
                }
                speakTutorReply(reply)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(statusMessage = "AI error: ${err.message}")
                }
                beginListening()
            }
        }
    }

    private fun speakTutorReply(text: String) {
        audioEngine.isForwardingToStt = false
        audioEngine.isAiSpeaking = true
        _uiState.update { it.copy(voiceState = VoiceState.SPEAKING) }

        ttsSpeaker.speak(text, speechRate = _uiState.value.speechRate) {
            // Only transition back to listening if we weren't interrupted via barge-in
            if (_uiState.value.voiceState == VoiceState.SPEAKING) {
                audioEngine.isAiSpeaking = false
                audioEngine.flushPreRollToStt()
                beginListening()
            }
        }
    }

    private fun queryFileName(uri: Uri): String? {
        return getApplication<Application>().contentResolver.query(
            uri, null, null, null, null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioEngine.stop()
        ttsSpeaker.release()
        sttEngine.release()
        llmTutor.release()
    }
}
