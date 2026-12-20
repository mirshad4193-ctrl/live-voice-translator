package com.example.ui.call

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.auth.GoogleSignInButton
import com.example.model.CallRoomStatus
import com.example.model.CallTurn
import com.example.model.LanguageCatalog
import com.example.model.SessionPhase
import com.example.model.SupportedLanguage
import com.example.ui.components.EndActionPill
import com.example.ui.components.LanguagePickerBottomSheet
import com.example.ui.components.LanguageSelectorCard
import com.example.ui.components.MicActivePill
import com.example.ui.components.ReactiveVoiceOrb
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletTertiary
import com.example.webrtc.WebRtcLinkState

@Composable
fun CallAuthGateScreen(
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    var authError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        VioletTertiary.copy(alpha = 0.09f),
                        ObsidianBg
                    ),
                    radius = 900f
                )
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = ObsidianSurfaceElevated,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(VioletTertiary.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Public,
                        contentDescription = null,
                        tint = VioletTertiary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.call_auth_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.call_auth_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )

                if (authError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CrimsonContainer
                    ) {
                        Text(
                            text = authError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(12.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                GoogleSignInButton(
                    onAuthSuccess = {
                        authError = null
                        onAuthSuccess()
                    },
                    onAuthError = { msg -> authError = msg }
                )

                Text(
                    text = "Face-to-Face mode works without signing in.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun InternetCallScreen(
    uiState: InternetCallUiState,
    recentRooms: RecentRoomsState,
    currentUserId: String,
    downloadedMlKitCodes: Set<String>,
    onSelectMyLanguage: (SupportedLanguage) -> Unit,
    onJoinCodeChanged: (String) -> Unit,
    onCreateCall: () -> Unit,
    onJoinCall: (String?) -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (uiState.isCallActive) {
        ActiveInternetCallView(
            uiState = uiState,
            currentUserId = currentUserId,
            onEndCall = onEndCall,
            modifier = modifier
        )
    } else {
        CallLobbyView(
            uiState = uiState,
            recentRooms = recentRooms,
            downloadedMlKitCodes = downloadedMlKitCodes,
            onSelectMyLanguage = onSelectMyLanguage,
            onJoinCodeChanged = onJoinCodeChanged,
            onCreateCall = onCreateCall,
            onJoinCall = onJoinCall,
            modifier = modifier
        )
    }
}

@Composable
private fun CallLobbyView(
    uiState: InternetCallUiState,
    recentRooms: RecentRoomsState,
    downloadedMlKitCodes: Set<String>,
    onSelectMyLanguage: (SupportedLanguage) -> Unit,
    onJoinCodeChanged: (String) -> Unit,
    onCreateCall: () -> Unit,
    onJoinCall: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPicker by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        VioletTertiary.copy(alpha = 0.08f),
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Internet Voice Call",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = "WebRTC peer-to-peer signaling with automatic two-way translated speech playback.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            LanguageSelectorCard(
                label = stringResource(R.string.my_language_label),
                language = uiState.myLanguage,
                accentColor = TealPrimary,
                isModelDownloaded = downloadedMlKitCodes.contains(uiState.myLanguage.mlKitCode),
                onClick = { showPicker = true },
                testTag = "select_call_language"
            )

            // Create new room card
            Surface(
                shape = MaterialTheme.shapes.large,
                color = ObsidianSurfaceElevated,
                border = BorderStroke(1.dp, VioletTertiary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Start a new translated call",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Creates a private 6-character call code via Firebase Firestore signaling.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Button(
                        onClick = onCreateCall,
                        enabled = !uiState.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("create_call_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VioletTertiary,
                            contentColor = ObsidianBg
                        )
                    ) {
                        if (uiState.isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = ObsidianBg
                            )
                        } else {
                            Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.create_call),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }

            // Join existing room card
            Surface(
                shape = MaterialTheme.shapes.large,
                color = ObsidianSurfaceElevated,
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Join with a call code",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    OutlinedTextField(
                        value = uiState.joinCodeInput,
                        onValueChange = onJoinCodeChanged,
                        label = { Text(stringResource(R.string.room_code_label)) },
                        placeholder = { Text(stringResource(R.string.room_code_hint), color = TextMuted) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            letterSpacing = 3.sp
                        ),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TealPrimary,
                            unfocusedBorderColor = ObsidianOutline,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("join_room_code_input")
                    )
                    OutlinedButton(
                        onClick = { onJoinCall(null) },
                        enabled = !uiState.isBusy && uiState.joinCodeInput.length >= 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("join_call_button"),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, TealPrimary.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = stringResource(R.string.join_call),
                            color = TealPrimary,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }

            if (uiState.errorMessage != null) {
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
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = CrimsonDanger, modifier = Modifier.size(18.dp))
                        Text(uiState.errorMessage, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }

            // Recent rooms list
            HorizontalDivider(color = ObsidianOutline)
            Text(
                text = "RECENT CALL ROOMS",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            when (recentRooms) {
                is RecentRoomsState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = TealPrimary
                        )
                    }
                }
                is RecentRoomsState.Error -> {
                    Text(
                        text = recentRooms.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberSecondary
                    )
                }
                is RecentRoomsState.Success -> {
                    if (recentRooms.rooms.isEmpty()) {
                        Text(
                            text = "No call rooms yet. Create one above to share a 6-character code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            recentRooms.rooms.take(4).forEach { room ->
                                val statusColor = when (room.parsedStatus) {
                                    CallRoomStatus.WAITING -> AmberSecondary
                                    CallRoomStatus.CONNECTING, CallRoomStatus.ACTIVE -> EmeraldActive
                                    CallRoomStatus.ENDED -> TextMuted
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ObsidianSurfaceElevated,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(
                                                text = room.id,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    letterSpacing = 1.5.sp
                                                ),
                                                color = TextPrimary
                                            )
                                            Text(
                                                text = "${LanguageCatalog.findByBcp47(room.hostLanguage).englishName}" +
                                                    (room.guestLanguage?.let { " ⇄ ${LanguageCatalog.findByBcp47(it).englishName}" } ?: ""),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }
                                        Text(
                                            text = room.parsedStatus.wireValue.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showPicker) {
        LanguagePickerBottomSheet(
            title = "Your call language",
            selected = uiState.myLanguage,
            downloadedCodes = downloadedMlKitCodes,
            onSelect = onSelectMyLanguage,
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun ActiveInternetCallView(
    uiState: InternetCallUiState,
    currentUserId: String,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onEndCall() }
    val context = LocalContext.current
    val room = uiState.activeRoom
    val waitingForPeer = (room?.participantUids?.size ?: 1) < 2

    val accent = when {
        uiState.phase == SessionPhase.SPEAKING -> AmberSecondary
        uiState.linkState == WebRtcLinkState.CONNECTED -> TealPrimary
        waitingForPeer -> VioletTertiary
        else -> TealPrimary
    }

    val listState = rememberLazyListState()
    LaunchedEffect(uiState.turns.size) {
        if (uiState.turns.isNotEmpty()) {
            listState.animateScrollToItem(uiState.turns.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.10f),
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
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = if (waitingForPeer) "WAITING" else uiState.linkState.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Show shareable room code only while waiting for the peer to join
            if (waitingForPeer && room != null) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = ObsidianSurfaceElevated,
                    border = BorderStroke(1.dp, VioletTertiary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "SHARE THIS CODE WITH THE OTHER CALLER",
                            style = MaterialTheme.typography.labelSmall,
                            color = VioletTertiary
                        )
                        Text(
                            text = room.id,
                            style = MaterialTheme.typography.displaySmall.copy(
                                letterSpacing = 5.sp
                            ),
                            color = TextPrimary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { copyCode(context, room.id) },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.testTag("copy_room_code_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.copy_code))
                            }
                            Button(
                                onClick = { shareCode(context, room.id) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VioletTertiary,
                                    contentColor = ObsidianBg
                                ),
                                modifier = Modifier.testTag("share_room_code_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.share_code))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            ReactiveVoiceOrb(
                accentColor = accent,
                rmsLevel = uiState.rmsLevel,
                phase = uiState.phase,
                centerBadge = if (uiState.peerLanguage != null) {
                    "${uiState.myLanguage.code}⇄${uiState.peerLanguage.code}"
                } else {
                    uiState.myLanguage.code
                }
            )

            Text(
                text = uiState.statusMessage,
                style = MaterialTheme.typography.titleMedium,
                color = accent,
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
                    modifier = Modifier.padding(top = 6.dp)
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

            Spacer(modifier = Modifier.height(10.dp))

            if (uiState.turns.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (waitingForPeer) {
                            "Once the second caller joins, live translation begins automatically."
                        } else {
                            "Speak normally in ${uiState.myLanguage.englishName}.\nYour voice is translated for the peer automatically."
                        },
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
                    items(uiState.turns, key = { it.id.ifBlank { "${it.senderUid}:${it.originalText}" } }) { turn ->
                        CallTurnBubble(turn = turn, isMine = turn.senderUid == currentUserId)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            EndActionPill(
                label = stringResource(R.string.end_call),
                onClick = onEndCall,
                testTag = "end_call_button"
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CallTurnBubble(turn: CallTurn, isMine: Boolean) {
    val accent = if (isMine) TealPrimary else AmberSecondary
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
            Text(
                text = if (isMine) "YOU · ${turn.sourceLanguage} → ${turn.targetLanguage}" else "PEER · ${turn.sourceLanguage} → ${turn.targetLanguage}",
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
            Text(
                text = turn.originalText,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Text(
                text = turn.translatedText,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        }
    }
}

private fun copyCode(context: Context, code: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("Call Code", code))
    Toast.makeText(context, "Call code $code copied", Toast.LENGTH_SHORT).show()
}

private fun shareCode(context: Context, code: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "Join my Live Voice Translator call with code: $code")
    }
    context.startActivity(Intent.createChooser(send, "Share call code"))
}
