package com.example.ui.conversation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.SessionPhase
import com.example.model.SpeakerSlot
import com.example.model.TranscriptEntry
import com.example.ui.components.EndActionPill
import com.example.ui.components.LanguagePickerBottomSheet
import com.example.ui.components.LanguageSelectorCard
import com.example.ui.components.MicActivePill
import com.example.ui.components.ReactiveVoiceOrb
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletTertiary

@Composable
fun ConversationScreen(
    uiState: ConversationUiState,
    onSelectPersonA: (com.example.model.SupportedLanguage) -> Unit,
    onSelectPersonB: (com.example.model.SupportedLanguage) -> Unit,
    onSwapLanguages: () -> Unit,
    onStartSession: () -> Unit,
    onEndSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (uiState.isSessionActive) {
        ActiveConversationView(
            uiState = uiState,
            onEndSession = onEndSession,
            modifier = modifier
        )
    } else {
        ConversationSetupView(
            uiState = uiState,
            onSelectPersonA = onSelectPersonA,
            onSelectPersonB = onSelectPersonB,
            onSwapLanguages = onSwapLanguages,
            onStartSession = onStartSession,
            modifier = modifier
        )
    }
}

@Composable
private fun ConversationSetupView(
    uiState: ConversationUiState,
    onSelectPersonA: (com.example.model.SupportedLanguage) -> Unit,
    onSelectPersonB: (com.example.model.SupportedLanguage) -> Unit,
    onSwapLanguages: () -> Unit,
    onStartSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pickerTarget by remember { mutableStateOf<SpeakerSlot?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        TealPrimary.copy(alpha = 0.08f),
                        ObsidianBg
                    ),
                    radius = 900f
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Subtitle chip
            Surface(
                shape = CircleShape,
                color = TealPrimary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, TealPrimary.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = TealPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "HANDS-FREE FACE-TO-FACE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TealPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Speak naturally.\nTranslation happens live.",
                style = MaterialTheme.typography.displaySmall,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Select both languages below. After starting, listening, translation, and voice playback run automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(26.dp))

            LanguageSelectorCard(
                label = stringResource(R.string.person_a_label),
                language = uiState.personALanguage,
                accentColor = TealPrimary,
                isModelDownloaded = uiState.downloadedMlKitCodes.contains(uiState.personALanguage.mlKitCode),
                onClick = { pickerTarget = SpeakerSlot.PERSON_A },
                testTag = "select_person_a_language"
            )

            // Centered Swap button overlapping between cards
            Box(
                modifier = Modifier
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = ObsidianSurfaceElevated,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    IconButton(
                        onClick = onSwapLanguages,
                        modifier = Modifier.testTag("swap_languages_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SwapVert,
                            contentDescription = stringResource(R.string.swap_languages),
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            LanguageSelectorCard(
                label = stringResource(R.string.person_b_label),
                language = uiState.personBLanguage,
                accentColor = AmberSecondary,
                isModelDownloaded = uiState.downloadedMlKitCodes.contains(uiState.personBLanguage.mlKitCode),
                onClick = { pickerTarget = SpeakerSlot.PERSON_B },
                testTag = "select_person_b_language"
            )

            if (uiState.errorMessage != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CrimsonContainer,
                    border = BorderStroke(1.dp, CrimsonDanger.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = CrimsonDanger,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = uiState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            if (!uiState.speechRecognitionAvailable) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Android SpeechRecognizer is unavailable on this device. Google Speech Services is required for live recognition.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberSecondary,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = onStartSession,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("start_session_button"),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TealPrimary,
                    contentColor = ObsidianBg
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.start_session),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Only End Session appears while active · Selections are remembered",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    pickerTarget?.let { slot ->
        LanguagePickerBottomSheet(
            title = if (slot == SpeakerSlot.PERSON_A) {
                "Person A language"
            } else {
                "Person B language"
            },
            selected = if (slot == SpeakerSlot.PERSON_A) uiState.personALanguage else uiState.personBLanguage,
            downloadedCodes = uiState.downloadedMlKitCodes,
            onSelect = { chosen ->
                if (slot == SpeakerSlot.PERSON_A) onSelectPersonA(chosen) else onSelectPersonB(chosen)
            },
            onDismiss = { pickerTarget = null }
        )
    }
}

@Composable
private fun ActiveConversationView(
    uiState: ConversationUiState,
    onEndSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onEndSession() }

    val activeAccent = when (uiState.phase) {
        SessionPhase.TRANSLATING, SessionPhase.PREPARING_MODELS -> VioletTertiary
        SessionPhase.SPEAKING -> if (uiState.activeSpeaker == SpeakerSlot.PERSON_A) AmberSecondary else TealPrimary
        SessionPhase.ERROR -> CrimsonDanger
        else -> if (uiState.activeSpeaker == SpeakerSlot.PERSON_A) TealPrimary else AmberSecondary
    }

    val centerCode = when (uiState.phase) {
        SessionPhase.SPEAKING -> if (uiState.activeSpeaker == SpeakerSlot.PERSON_A) {
            uiState.personBLanguage.code
        } else {
            uiState.personALanguage.code
        }
        else -> if (uiState.activeSpeaker == SpeakerSlot.PERSON_A) {
            uiState.personALanguage.code
        } else {
            uiState.personBLanguage.code
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(uiState.transcript.size) {
        if (uiState.transcript.isNotEmpty()) {
            listState.animateScrollToItem(uiState.transcript.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        activeAccent.copy(alpha = 0.10f),
                        ObsidianBg,
                        ObsidianBg
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Slim top status row (no action buttons during active session!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MicActivePill(
                    isMicActive = uiState.isMicActive,
                    isSpeaking = uiState.phase == SessionPhase.SPEAKING,
                    elapsedSeconds = uiState.elapsedSeconds
                )
                Surface(
                    shape = CircleShape,
                    color = ObsidianSurfaceElevated,
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Text(
                        text = "${uiState.personALanguage.code} ⇄ ${uiState.personBLanguage.code}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            ReactiveVoiceOrb(
                accentColor = activeAccent,
                rmsLevel = uiState.rmsLevel,
                phase = uiState.phase,
                centerBadge = centerCode
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = uiState.statusMessage,
                style = MaterialTheme.typography.titleMedium,
                color = activeAccent,
                textAlign = TextAlign.Center
            )

            AnimatedVisibility(
                visible = uiState.partialTranscript.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Text(
                    text = "\"${uiState.partialTranscript}\"",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp, start = 12.dp, end = 12.dp)
                )
            }

            if (uiState.warningBanner != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AmberSecondary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = uiState.warningBanner,
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Live conversation transcript
            if (uiState.transcript.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Start speaking in ${uiState.personALanguage.englishName}.\nTranslations appear and play automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.transcript, key = { it.id }) { entry ->
                        ConversationTurnBubble(entry = entry)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // ONLY essential control during active session
            EndActionPill(
                label = stringResource(R.string.end_session),
                onClick = onEndSession,
                testTag = "end_session_button"
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ConversationTurnBubble(entry: TranscriptEntry) {
    val isPersonA = entry.speaker == SpeakerSlot.PERSON_A
    val accent = if (isPersonA) TealPrimary else AmberSecondary
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(accent, CircleShape)
                )
                Text(
                    text = "${if (isPersonA) "Person A" else "Person B"} · ${entry.sourceLanguage.code} → ${entry.targetLanguage.code}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
            Text(
                text = entry.originalText,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Text(
                text = entry.translatedText,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
    }
}
