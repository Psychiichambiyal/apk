package com.englishtutor.offline.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.englishtutor.offline.llm.ChatTurn
import com.englishtutor.offline.llm.PracticeScenario

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TutorAppScreen(
    state: TutorUiState,
    onDownloadVosk: () -> Unit,
    onImportLlmUri: (android.net.Uri) -> Unit,
    onStartSession: () -> Unit,
    onStopSession: () -> Unit,
    onOrbClick: () -> Unit,
    onSelectScenario: (PracticeScenario) -> Unit,
    onToggleBargeIn: (Boolean) -> Unit,
    onSetSpeechRate: (Float) -> Unit
) {
    val context = LocalContext.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted && state.isSetupComplete) {
            onStartSession()
        }
    }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportLlmUri(uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "SpeakEasy Tutor",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "100% Offline • \$0 Forever",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { padding ->
        if (!state.isSetupComplete || state.isLoadingModels) {
            SetupView(
                state = state,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                onDownloadVosk = onDownloadVosk,
                onPickLlmFile = { modelPickerLauncher.launch(arrayOf("*/*")) },
                onContinue = {
                    if (hasMicPermission) {
                        onStartSession()
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            )
        } else {
            ConversationView(
                state = state,
                hasMicPermission = hasMicPermission,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onOrbClick = onOrbClick,
                onStopSession = onStopSession,
                onSelectScenario = onSelectScenario,
                onToggleBargeIn = onToggleBargeIn,
                onSetSpeechRate = onSetSpeechRate
            )
        }
    }
}

@Composable
private fun SetupView(
    state: TutorUiState,
    modifier: Modifier = Modifier,
    onDownloadVosk: () -> Unit,
    onPickLlmFile: () -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "One-Time Offline Setup",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Once these two free models are on your phone, the app works with zero internet and zero cost.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Step 1: Vosk Offline Speech Recognition (~40 MB)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "1. Offline Speech Recognition (~40 MB)",
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.isVoskReady) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Ready",
                            tint = Color(0xFF2E7D32)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (state.voskDownloadProgress != null) {
                    LinearProgressIndicator(
                        progress = { state.voskDownloadProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Downloading Vosk English model...",
                        style = MaterialTheme.typography.labelMedium
                    )
                } else if (!state.isVoskReady) {
                    Button(onClick = onDownloadVosk) {
                        Text("Download Free Speech Model")
                    }
                } else {
                    Text(
                        text = "Installed on phone",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF2E7D32)
                    )
                }
            }
        }

        // Step 2: MediaPipe Offline LLM (.task / .bin)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "2. On-Device AI Tutor (.task / .bin)",
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.llmFileName != null) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Ready",
                            tint = Color(0xFF2E7D32)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Select a free quantized MediaPipe model file (e.g. Gemma 2 2B or Gemma 3 1B .task) saved on your phone.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (state.llmImportProgress != null) {
                    LinearProgressIndicator(
                        progress = { state.llmImportProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Importing model into app...", style = MaterialTheme.typography.labelMedium)
                } else {
                    OutlinedButton(onClick = onPickLlmFile) {
                        Text(if (state.llmFileName == null) "Select Model File" else "Change (${state.llmFileName})")
                    }
                }
            }
        }

        state.statusMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onContinue,
            enabled = state.isVoskReady && state.llmFileName != null && !state.isLoadingModels,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            if (state.isLoadingModels) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Loading AI on phone...")
            } else {
                Text("Start Speaking Practice")
            }
        }
    }
}

@Composable
private fun ConversationView(
    state: TutorUiState,
    hasMicPermission: Boolean,
    modifier: Modifier = Modifier,
    onRequestMic: () -> Unit,
    onOrbClick: () -> Unit,
    onStopSession: () -> Unit,
    onSelectScenario: (PracticeScenario) -> Unit,
    onToggleBargeIn: (Boolean) -> Unit,
    onSetSpeechRate: (Float) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(modifier = modifier) {
        // Scenario chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PracticeScenario.entries.forEach { scenario ->
                FilterChip(
                    selected = state.scenario == scenario,
                    onClick = { onSelectScenario(scenario) },
                    label = { Text(scenario.title) }
                )
            }
        }

        // Chat transcript
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.messages) { turn ->
                ChatBubble(turn = turn)
            }
            if (state.livePartialText.isNotBlank()) {
                item {
                    ChatBubble(
                        turn = ChatTurn(isUser = true, text = "${state.livePartialText}..."),
                        isPartial = true
                    )
                }
            }
        }

        // Voice Orb & Controls
        Surface(
            tonalElevation = 3.dp,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val orbColor by animateColorAsState(
                    targetValue = when (state.voiceState) {
                        VoiceState.IDLE -> MaterialTheme.colorScheme.primary
                        VoiceState.LISTENING -> Color(0xFF1E88E5)
                        VoiceState.THINKING -> Color(0xFF8E24AA)
                        VoiceState.SPEAKING -> Color(0xFF2E7D32)
                    },
                    label = "orbColor"
                )
                val targetScale = when (state.voiceState) {
                    VoiceState.LISTENING -> 1f + state.micAmplitude * 0.28f
                    VoiceState.SPEAKING -> 1.08f
                    else -> 1f
                }
                val scale by animateFloatAsState(targetValue = targetScale, label = "orbScale")

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(84.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .background(orbColor)
                        .clickable {
                            if (!hasMicPermission) onRequestMic() else onOrbClick()
                        }
                ) {
                    if (state.voiceState == VoiceState.THINKING) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp)
                        )
                    } else {
                        Icon(
                            imageVector = when (state.voiceState) {
                                VoiceState.IDLE -> Icons.Rounded.PlayArrow
                                VoiceState.LISTENING -> Icons.Rounded.Mic
                                VoiceState.SPEAKING -> Icons.Rounded.GraphicEq
                                VoiceState.THINKING -> Icons.Rounded.Mic
                            },
                            contentDescription = "Voice status",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = when (state.voiceState) {
                        VoiceState.IDLE -> "Tap to Start Talking"
                        VoiceState.LISTENING -> "Listening... speak naturally"
                        VoiceState.THINKING -> "Thinking..."
                        VoiceState.SPEAKING ->
                            if (state.autoBargeIn) "Speaking — talk anytime to interrupt"
                            else "Speaking..."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Settings row: Barge-in toggle + Speed + Stop
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Interrupt", style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = state.autoBargeIn,
                            onCheckedChange = onToggleBargeIn
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0.75f to "Slow", 0.9f to "Norm").forEach { (rate, label) ->
                            FilterChip(
                                selected = kotlin.math.abs(state.speechRate - rate) < 0.05f,
                                onClick = { onSetSpeechRate(rate) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    if (state.voiceState != VoiceState.IDLE) {
                        OutlinedButton(onClick = onStopSession) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Stop",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(turn: ChatTurn, isPartial: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (turn.isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            color = when {
                isPartial -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                turn.isUser -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.secondaryContainer
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            Text(
                text = turn.text,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
