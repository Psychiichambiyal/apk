package com.englishtutor.offline

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.englishtutor.offline.ui.TutorAppScreen
import com.englishtutor.offline.ui.TutorViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: TutorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val state by viewModel.uiState.collectAsState()
                TutorAppScreen(
                    state = state,
                    onDownloadVosk = viewModel::downloadVoskModel,
                    onImportLlmUri = viewModel::importLlmModel,
                    onStartSession = viewModel::initializeAndStartSession,
                    onStopSession = viewModel::stopConversation,
                    onOrbClick = viewModel::manualInterruptOrFinish,
                    onSelectScenario = viewModel::selectScenario,
                    onToggleBargeIn = viewModel::toggleAutoBargeIn,
                    onSetSpeechRate = viewModel::setSpeechRate
                )
            }
        }
    }
}
