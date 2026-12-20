package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.LanguageCatalog
import com.example.model.SessionPhase
import com.example.model.SupportedLanguage
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletTertiary
import kotlin.math.PI
import kotlin.math.sin

fun formatDuration(seconds: Long): String {
    val mins = seconds / 60L
    val secs = seconds % 60L
    return "%02d:%02d".format(mins, secs)
}

@Composable
fun MicActivePill(
    isMicActive: Boolean,
    isSpeaking: Boolean,
    elapsedSeconds: Long,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "micPulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val dotColor by animateColorAsState(
        targetValue = when {
            isMicActive -> EmeraldActive
            isSpeaking -> VioletTertiary
            else -> TextMuted
        },
        label = "dotColor"
    )

    val containerColor = when {
        isMicActive -> EmeraldContainer.copy(alpha = 0.9f)
        isSpeaking -> VioletTertiary.copy(alpha = 0.16f)
        else -> ObsidianSurfaceElevated
    }

    val labelText = when {
        isMicActive -> stringResource(R.string.mic_active)
        isSpeaking -> stringResource(R.string.mic_paused_speaking)
        else -> stringResource(R.string.mic_off)
    }

    Surface(
        modifier = modifier.testTag("mic_status_pill"),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = dotColor.copy(alpha = if (isMicActive || isSpeaking) 0.55f else 0.25f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = if (isMicActive) pulse else 1f))
            )
            Icon(
                imageVector = when {
                    isMicActive -> Icons.Filled.Mic
                    isSpeaking -> Icons.Filled.VolumeUp
                    else -> Icons.Filled.MicOff
                },
                contentDescription = labelText,
                tint = dotColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isMicActive || isSpeaking) TextPrimary else TextSecondary
            )
            Text(
                text = "·",
                color = TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                text = formatDuration(elapsedSeconds),
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
fun ReactiveVoiceOrb(
    accentColor: Color,
    rmsLevel: Float,
    phase: SessionPhase,
    centerBadge: String,
    modifier: Modifier = Modifier
) {
    val animatedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 320f),
        label = "rmsLevel"
    )
    val animatedAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(350),
        label = "orbAccent"
    )

    val infinite = rememberInfiniteTransition(label = "orbMotion")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    Box(
        modifier = modifier.size(216.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            val activity = when (phase) {
                SessionPhase.LISTENING -> 0.45f + animatedRms * 0.55f
                SessionPhase.SPEAKING -> 0.72f
                SessionPhase.TRANSLATING, SessionPhase.PREPARING_MODELS -> 0.35f
                SessionPhase.IDLE, SessionPhase.ERROR -> 0.08f
            }

            // Outer ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animatedAccent.copy(alpha = 0.28f * breathe),
                        animatedAccent.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                radius = maxR,
                center = center
            )

            // Reactive outer acoustic ring
            val ringRadius = maxR * (0.58f + activity * 0.19f) * breathe
            drawCircle(
                color = animatedAccent.copy(alpha = 0.32f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            // Inner core circle
            val coreRadius = maxR * 0.48f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        animatedAccent.copy(alpha = 0.30f),
                        ObsidianSurface.copy(alpha = 0.96f)
                    ),
                    center = center,
                    radius = coreRadius
                ),
                radius = coreRadius,
                center = center
            )
            drawCircle(
                color = animatedAccent.copy(alpha = 0.85f),
                radius = coreRadius,
                center = center,
                style = Stroke(width = 2.5.dp.toPx())
            )

            // Center 5-bar waveform inside lower half of core
            val barCount = 5
            val barWidth = 4.dp.toPx()
            val gap = 6.dp.toPx()
            val totalW = barCount * barWidth + (barCount - 1) * gap
            val startX = center.x - totalW / 2f
            val baseY = center.y + 18.dp.toPx()

            for (i in 0 until barCount) {
                val sinFactor = ((sin(wavePhase + i * 0.85f) + 1f) / 2f)
                val heightFrac = when (phase) {
                    SessionPhase.LISTENING -> (0.22f + activity * (0.28f + 0.50f * sinFactor))
                    SessionPhase.SPEAKING -> (0.30f + 0.65f * sinFactor)
                    SessionPhase.TRANSLATING, SessionPhase.PREPARING_MODELS -> (0.20f + 0.25f * sinFactor)
                    SessionPhase.IDLE, SessionPhase.ERROR -> 0.14f
                }
                val h = 32.dp.toPx() * heightFrac.coerceIn(0.12f, 1f)
                val x = startX + i * (barWidth + gap)
                drawRoundRect(
                    color = animatedAccent,
                    topLeft = Offset(x, baseY - h / 2f),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(bottom = 26.dp)
        ) {
            Text(
                text = centerBadge,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                ),
                color = TextPrimary
            )
        }
    }
}

@Composable
fun LanguageSelectorCard(
    label: String,
    language: SupportedLanguage,
    accentColor: Color,
    isModelDownloaded: Boolean?,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = language.code,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = language.englishName,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = language.nativeName,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (isModelDownloaded != null) {
                        Text("·", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                        Icon(
                            imageVector = if (isModelDownloaded) Icons.Filled.CloudDone else Icons.Filled.CloudDownload,
                            contentDescription = null,
                            tint = if (isModelDownloaded) EmeraldActive else TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isModelDownloaded) "Offline ready" else "~30 MB on start",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isModelDownloaded) EmeraldActive else TextMuted
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = "Change $label",
                tint = TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun EndActionPill(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .testTag(testTag),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = CrimsonDanger,
            contentColor = TextPrimary
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Stop,
            contentDescription = null,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguagePickerBottomSheet(
    title: String,
    selected: SupportedLanguage,
    downloadedCodes: Set<String>,
    onSelect: (SupportedLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var search by remember { mutableStateOf("") }
    val filtered = remember(search) {
        val q = search.trim()
        if (q.isEmpty()) LanguageCatalog.supported
        else LanguageCatalog.supported.filter {
            it.englishName.contains(q, ignoreCase = true) ||
                it.nativeName.contains(q, ignoreCase = true) ||
                it.code.contains(q, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search language", color = TextMuted) },
                leadingIcon = {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary)
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TealPrimary,
                    unfocusedBorderColor = ObsidianOutline,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = ObsidianSurfaceElevated,
                    unfocusedContainerColor = ObsidianSurfaceElevated
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("language_search_input")
            )
            Spacer(modifier = Modifier.height(12.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filtered, key = { it.bcp47 }) { lang ->
                    val isSelected = lang.bcp47 == selected.bcp47
                    val isDownloaded = downloadedCodes.contains(lang.mlKitCode)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelect(lang)
                                onDismiss()
                            },
                        color = if (isSelected) TealPrimary.copy(alpha = 0.14f) else ObsidianSurfaceElevated,
                        border = if (isSelected) BorderStroke(1.dp, TealPrimary.copy(alpha = 0.6f)) else null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lang.code,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) TealPrimary else TextSecondary,
                                modifier = Modifier.width(34.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = lang.englishName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = TextPrimary
                                )
                                Text(
                                    text = lang.nativeName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            if (isDownloaded) {
                                Icon(
                                    imageVector = Icons.Filled.CloudDone,
                                    contentDescription = "Offline model downloaded",
                                    tint = EmeraldActive,
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(18.dp)
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = TealPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LimitsInfoSheet(
    userEmail: String?,
    onSignOut: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = TealPrimary
                )
                Text(
                    text = stringResource(R.string.info_limits_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
            }

            LimitItem(
                title = "100% Free Technology",
                body = "Uses native Android SpeechRecognizer, Android TextToSpeech, Google ML Kit on-device translation, Stream WebRTC (free Google STUN), and Firebase Firestore free-tier signaling."
            )
            LimitItem(
                title = "Automatic Turn Handling",
                body = "Face-to-face mode alternates listening between Person A and Person B automatically after each spoken translation so the mic never hears its own voice output."
            )
            LimitItem(
                title = "Language & Offline Model Limits",
                body = "ML Kit downloads ~30 MB per language once (internet required for first download). SpeechRecognizer accuracy and TTS voice availability depend on installed Google/device voice packs."
            )
            LimitItem(
                title = "Internet Call Network Limits",
                body = "Internet calls use free STUN servers for direct peer-to-peer WebRTC DataChannel connections without paid TURN relays. Strict firewalls or symmetric NATs may block direct P2P; translated speech turns still sync via Firestore."
            )

            if (userEmail != null && onSignOut != null) {
                HorizontalDivider(color = ObsidianOutline)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Signed in with Google",
                            style = MaterialTheme.typography.labelSmall,
                            color = TealPrimary
                        )
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onSignOut()
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.testTag("sheet_sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = AmberSecondary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.sign_out), color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun LimitItem(title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurfaceElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TealPrimary
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}
