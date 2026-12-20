package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOutGoogle
import com.example.data.CallSignalingRepository
import com.example.data.LanguagePreferencesRepository
import com.example.engine.SpeechEngine
import com.example.engine.TranslationEngine
import com.example.engine.TtsEngine
import com.example.ui.call.CallAuthGateScreen
import com.example.ui.call.InternetCallScreen
import com.example.ui.call.InternetCallViewModel
import com.example.ui.components.LimitsInfoSheet
import com.example.ui.conversation.ConversationScreen
import com.example.ui.conversation.ConversationViewModel
import com.example.ui.theme.LiveVoiceTranslatorTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppTab {
    CONVERSATION,
    INTERNET_CALL
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            LiveVoiceTranslatorTheme {
                LiveVoiceTranslatorApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveVoiceTranslatorApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var selectedTab by remember { mutableStateOf(AppTab.CONVERSATION) }
    var showLimitsSheet by remember { mutableStateOf(false) }
    var showMicDialog by remember { mutableStateOf(false) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var triedAutoSignIn by remember { mutableStateOf(false) }
    var isCallActive by remember { mutableStateOf(false) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val conversationViewModel: ConversationViewModel = viewModel(
        key = "face_to_face",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                ConversationViewModel(
                    preferencesRepository = LanguagePreferencesRepository(app),
                    translationEngine = TranslationEngine(),
                    speechEngine = SpeechEngine(app),
                    ttsEngine = TtsEngine(app)
                )
            }
        }
    )
    val conversationState by conversationViewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingMicAction
        pendingMicAction = null
        if (granted) {
            action?.invoke()
        } else {
            showMicDialog = true
        }
    }

    fun runWithMicPermission(action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingMicAction = action
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Gentle silent auto sign-in only when the user visits the Internet Call tab while signed out
    LaunchedEffect(selectedTab, currentUser) {
        if (selectedTab == AppTab.INTERNET_CALL && currentUser == null && !triedAutoSignIn) {
            triedAutoSignIn = true
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = { },
                scope = scope
            )
        }
    }

    val hideChrome = conversationState.isSessionActive || isCallActive

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (!hideChrome) {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Live Voice",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Surface(
                                shape = CircleShape,
                                color = TealPrimary.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "FREE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TealPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showLimitsSheet = true },
                            modifier = Modifier.testTag("info_limits_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = stringResource(R.string.info_limits_title),
                                tint = TextSecondary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = ObsidianSurface
                    )
                )
            }
        },
        bottomBar = {
            if (!hideChrome) {
                NavigationBar(
                    containerColor = ObsidianSurface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == AppTab.CONVERSATION,
                        onClick = { selectedTab = AppTab.CONVERSATION },
                        icon = {
                            Icon(
                                imageVector = if (selectedTab == AppTab.CONVERSATION) {
                                    Icons.Filled.RecordVoiceOver
                                } else {
                                    Icons.Outlined.RecordVoiceOver
                                },
                                contentDescription = stringResource(R.string.tab_conversation)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.tab_conversation),
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TealPrimary,
                            selectedTextColor = TealPrimary,
                            indicatorColor = TealPrimary.copy(alpha = 0.16f),
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_conversation")
                    )
                    NavigationBarItem(
                        selected = selectedTab == AppTab.INTERNET_CALL,
                        onClick = { selectedTab = AppTab.INTERNET_CALL },
                        icon = {
                            Icon(
                                imageVector = if (selectedTab == AppTab.INTERNET_CALL) {
                                    Icons.Filled.Call
                                } else {
                                    Icons.Outlined.Call
                                },
                                contentDescription = stringResource(R.string.tab_call)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.tab_call),
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TealPrimary,
                            selectedTextColor = TealPrimary,
                            indicatorColor = TealPrimary.copy(alpha = 0.16f),
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("nav_internet_call")
                    )
                }
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)

        when (selectedTab) {
            AppTab.CONVERSATION -> {
                ConversationScreen(
                    uiState = conversationState,
                    onSelectPersonA = conversationViewModel::selectPersonALanguage,
                    onSelectPersonB = conversationViewModel::selectPersonBLanguage,
                    onSwapLanguages = conversationViewModel::swapLanguages,
                    onStartSession = { runWithMicPermission { conversationViewModel.startSession() } },
                    onEndSession = conversationViewModel::endSession,
                    modifier = contentModifier
                )
            }

            AppTab.INTERNET_CALL -> {
                val user = currentUser
                if (user == null) {
                    LaunchedEffect(Unit) { isCallActive = false }
                    CallAuthGateScreen(
                        onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                        modifier = contentModifier
                    )
                } else {
                    val uid = user.uid
                    key(uid) {
                        val callViewModel: InternetCallViewModel = viewModel(
                            key = uid,
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[APPLICATION_KEY])
                                    val dbId = app.getString(R.string.firestore_database_id)
                                    val db = FirebaseFirestore.getInstance(dbId)
                                    InternetCallViewModel(
                                        context = app,
                                        currentUserId = uid,
                                        signalingRepo = CallSignalingRepository(db),
                                        preferencesRepository = LanguagePreferencesRepository(app),
                                        translationEngine = TranslationEngine(),
                                        speechEngine = SpeechEngine(app),
                                        ttsEngine = TtsEngine(app)
                                    )
                                }
                            }
                        )
                        val callState by callViewModel.uiState.collectAsStateWithLifecycle()
                        val recentRooms by callViewModel.recentRooms.collectAsStateWithLifecycle()

                        LaunchedEffect(callState.isCallActive) {
                            isCallActive = callState.isCallActive
                        }

                        InternetCallScreen(
                            uiState = callState,
                            recentRooms = recentRooms,
                            currentUserId = uid,
                            downloadedMlKitCodes = conversationState.downloadedMlKitCodes,
                            onSelectMyLanguage = callViewModel::selectMyLanguage,
                            onJoinCodeChanged = callViewModel::onJoinCodeChanged,
                            onCreateCall = { runWithMicPermission { callViewModel.createCall() } },
                            onJoinCall = { code -> runWithMicPermission { callViewModel.joinCall(code) } },
                            onEndCall = callViewModel::endCall,
                            modifier = contentModifier
                        )
                    }
                }
            }
        }
    }

    if (showLimitsSheet) {
        LimitsInfoSheet(
            userEmail = currentUser?.email,
            onSignOut = if (currentUser != null) {
                {
                    isCallActive = false
                    signOutGoogle(credentialManager, scope) {
                        currentUser = null
                    }
                }
            } else null,
            onDismiss = { showLimitsSheet = false }
        )
    }

    if (showMicDialog) {
        AlertDialog(
            onDismissRequest = { showMicDialog = false },
            containerColor = ObsidianSurface,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Filled.Mic,
                    contentDescription = null,
                    tint = TealPrimary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.permission_mic_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.permission_mic_desc),
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMicDialog = false
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        context.startActivity(intent)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TealPrimary,
                        contentColor = ObsidianBg
                    )
                ) {
                    Text(stringResource(R.string.open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicDialog = false }) {
                    Text("Not now", color = TextSecondary)
                }
            }
        )
    }
}
