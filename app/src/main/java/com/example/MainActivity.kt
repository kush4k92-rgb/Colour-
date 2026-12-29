package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppScreen
import com.example.overlay.FloatingBubbleService
import com.example.ui.VesperViewModel
import com.example.ui.components.AddProviderSheet
import com.example.ui.components.ChatHistoryDrawerContent
import com.example.ui.components.ModelSelectorSheet
import com.example.ui.screens.AiProvidersScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.theme.VesperTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            VesperTheme {
                val vm: VesperViewModel = viewModel()
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                val snackbarHostState = remember { SnackbarHostState() }

                val currentScreen by vm.currentScreen.collectAsStateWithLifecycle()
                val sessions by vm.sessions.collectAsStateWithLifecycle()
                val activeSessionId by vm.activeSessionId.collectAsStateWithLifecycle()
                val messages by vm.messages.collectAsStateWithLifecycle()
                val providers by vm.providers.collectAsStateWithLifecycle()
                val pinnedModels by vm.pinnedModels.collectAsStateWithLifecycle()
                val preferences by vm.preferences.collectAsStateWithLifecycle()
                val status by vm.assistantStatus.collectAsStateWithLifecycle()
                val amplitude by vm.voiceManager.amplitude.collectAsStateWithLifecycle()
                val partialTranscript by vm.voiceManager.partialTranscript.collectAsStateWithLifecycle()
                val activeVoiceBackend by vm.activeVoiceBackend.collectAsStateWithLifecycle()
                val activeModelLabel by vm.activeModelLabel.collectAsStateWithLifecycle()
                val activeModelIsLive by vm.activeModelIsLive.collectAsStateWithLifecycle()
                val isBubbleRunning by vm.isBubbleRunning.collectAsStateWithLifecycle()
                val attachment by vm.attachment.collectAsStateWithLifecycle()
                val showAddProviderSheet by vm.showAddProviderSheet.collectAsStateWithLifecycle()
                val editingProvider by vm.editingProvider.collectAsStateWithLifecycle()
                val showModelSelector by vm.showModelSelector.collectAsStateWithLifecycle()

                LaunchedEffect(Unit) {
                    vm.snackbarEvents.collect { msg ->
                        snackbarHostState.showSnackbar(msg)
                    }
                }

                // Runtime Microphone permission launcher
                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { granted ->
                    if (granted) {
                        vm.toggleVoiceMode()
                    } else {
                        vm.emitToast("Microphone permission is required for Live Voice.")
                    }
                }

                // Notification permission launcher (Android 13+) for floating bubble FGS
                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) { _ ->
                    // Proceed to check overlay permission regardless
                    if (Settings.canDrawOverlays(context)) {
                        FloatingBubbleService.start(context)
                        vm.emitToast("Floating assistant bubble enabled")
                    }
                }

                // Zero-permission document attachment picker (SAF)
                val attachmentPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    uri?.let { vm.attachUri(it) }
                }

                val handleMicAction: () -> Unit = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        vm.toggleVoiceMode()
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }

                val handleToggleBubble: () -> Unit = {
                    if (isBubbleRunning) {
                        FloatingBubbleService.stop(context)
                        vm.emitToast("Floating bubble closed")
                    } else if (!Settings.canDrawOverlays(context)) {
                        vm.emitToast("Allow 'Display over other apps' for the floating bubble")
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        )
                        runCatching { context.startActivity(intent) }
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        FloatingBubbleService.start(context)
                        vm.emitToast("Floating assistant bubble enabled")
                    }
                }

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = currentScreen == AppScreen.CHAT,
                    drawerContent = {
                        ChatHistoryDrawerContent(
                            sessions = sessions,
                            activeSessionId = activeSessionId,
                            onNewChat = {
                                scope.launch { drawerState.close() }
                                vm.startNewChat()
                            },
                            onSelectSession = { sid ->
                                scope.launch { drawerState.close() }
                                vm.selectSession(sid)
                            },
                            onToggleBookmark = vm::toggleBookmark,
                            onRenameSession = vm::renameSession,
                            onDeleteSession = vm::deleteSession,
                            onClearAll = vm::clearAllSessions,
                        )
                    },
                ) {
                    when (currentScreen) {
                        AppScreen.CHAT -> {
                            ChatScreen(
                                messages = messages,
                                status = status,
                                amplitude = amplitude,
                                partialTranscript = partialTranscript,
                                activeVoiceBackend = activeVoiceBackend,
                                routerMode = preferences.routerMode,
                                activeModelLabel = activeModelLabel,
                                activeModelIsLive = activeModelIsLive,
                                hasProviders = providers.isNotEmpty(),
                                isBubbleRunning = isBubbleRunning,
                                attachment = attachment,
                                snackbarHostState = snackbarHostState,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onOpenSettings = { vm.navigateTo(AppScreen.AI_HUB) },
                                onSelectRouterMode = vm::setRouterMode,
                                onToggleBubble = handleToggleBubble,
                                onOpenModelSelector = vm::openModelSelector,
                                onOpenAddProvider = { vm.openAddProviderSheet(null) },
                                onAttachClick = {
                                    attachmentPicker.launch(arrayOf("text/*", "application/json", "image/*", "*/*"))
                                },
                                onClearAttachment = vm::clearAttachment,
                                onSendMessage = { vm.sendMessage(it, isVoice = false) },
                                onMicClick = handleMicAction,
                                onSpeakMessage = vm::speakMessage,
                                onCopied = { vm.emitToast("Copied to clipboard") },
                            )
                        }

                        AppScreen.AI_HUB -> {
                            AiProvidersScreen(
                                providers = providers,
                                pinnedModels = pinnedModels,
                                preferences = preferences,
                                isBubbleRunning = isBubbleRunning,
                                snackbarHostState = snackbarHostState,
                                maskedKeyFor = vm::maskedKeyFor,
                                onBack = { vm.navigateTo(AppScreen.CHAT) },
                                onSelectRouterMode = vm::setRouterMode,
                                onToggleFreeOnly = vm::setFreeModelsOnly,
                                onToggleAutoSpeak = vm::setVoiceAutoSpeak,
                                onToggleHandsFree = vm::setHandsFreeLoop,
                                onSelectVoiceEngineMode = vm::setVoiceEngineMode,
                                onSelectVoicePersona = vm::setVoicePersona,
                                onToggleBubble = handleToggleBubble,
                                onAddProvider = { vm.openAddProviderSheet(null) },
                                onEditProvider = { vm.openAddProviderSheet(it) },
                                onDeleteProvider = vm::deleteProvider,
                                onToggleProviderEnabled = vm::setProviderEnabled,
                                onTogglePinProvider = vm::togglePinForProvider,
                                onReorderProviders = vm::reorderProviders,
                            )
                        }
                    }
                }

                if (showModelSelector) {
                    ModelSelectorSheet(
                        providers = providers,
                        pinnedModels = pinnedModels,
                        activeProviderId = preferences.activeProviderId,
                        activeModelId = preferences.activeModelId,
                        modelsForProvider = vm::modelsFor,
                        onSelectModel = vm::selectActiveModel,
                        onTogglePin = vm::togglePinModel,
                        onAddProviderClick = { vm.openAddProviderSheet(null) },
                        onDismiss = vm::closeModelSelector,
                    )
                }

                if (showAddProviderSheet) {
                    AddProviderSheet(
                        editing = editingProvider,
                        hasExistingKey = editingProvider?.let { vm.repository.keyStore.hasKey(it.id) } ?: false,
                        onTestConnection = vm.repository::testDraftProvider,
                        onFetchModels = vm.repository::fetchLiveModels,
                        onSave = vm::saveProvider,
                        onDismiss = vm::closeAddProviderSheet,
                    )
                }
            }
        }
    }
}
