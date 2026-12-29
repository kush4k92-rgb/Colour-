package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.local.PinnedModelEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.VesperPreferences
import com.example.data.model.RouterMode
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusHealthy
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VesperCyan
import com.example.ui.theme.VesperCyanDim

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiProvidersScreen(
    providers: List<ProviderConfigEntity>,
    pinnedModels: List<PinnedModelEntity>,
    preferences: VesperPreferences,
    isBubbleRunning: Boolean,
    snackbarHostState: SnackbarHostState,
    maskedKeyFor: (String) -> String,
    onBack: () -> Unit,
    onSelectRouterMode: (RouterMode) -> Unit,
    onToggleFreeOnly: (Boolean) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleHandsFree: (Boolean) -> Unit,
    onSelectVoiceEngineMode: (com.example.data.model.VoiceEngineMode) -> Unit,
    onSelectVoicePersona: (String) -> Unit,
    onToggleBubble: () -> Unit,
    onAddProvider: () -> Unit,
    onEditProvider: (ProviderConfigEntity) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onToggleProviderEnabled: (String, Boolean) -> Unit,
    onTogglePinProvider: (ProviderConfigEntity) -> Unit,
    onReorderProviders: (List<ProviderConfigEntity>) -> Unit,
) {
    BackHandler(onBack = onBack)

    var routerMenuExpanded by remember { mutableStateOf(false) }
    var voiceEngineExpanded by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ProviderConfigEntity?>(null) }

    // Local reorderable list mirrored with DB
    var orderedList by remember { mutableStateOf(providers) }
    LaunchedEffect(providers) { orderedList = providers }

    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val pinnedKeys = remember(pinnedModels) {
        pinnedModels.map { "${it.providerId}::${it.modelId}" }.toSet()
    }

    Scaffold(
        containerColor = ObsidianVoid,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("ai_hub_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = TextPrimary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.ai_providers_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = StatusHealthy,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(R.string.ai_providers_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusHealthy,
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddProvider,
                containerColor = VesperCyan,
                contentColor = ObsidianVoid,
                shape = CircleShape,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_provider_fab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_add_provider),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 104.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 700.dp),
            ) {
                // --- Router & Mode Card ---
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(GlassSurface)
                            .border(1.dp, GlassStroke, RoundedCornerShape(22.dp))
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "ROUTER & MODE",
                            style = MaterialTheme.typography.labelMedium,
                            color = VesperCyan,
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        ExposedDropdownMenuBox(
                            expanded = routerMenuExpanded,
                            onExpandedChange = { routerMenuExpanded = it },
                        ) {
                            OutlinedTextField(
                                value = "${preferences.routerMode.label} — ${preferences.routerMode.description}",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(stringResource(R.string.smart_router_label)) },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = routerMenuExpanded)
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = GlassSurfaceElevated,
                                    unfocusedContainerColor = GlassSurfaceElevated,
                                    focusedBorderColor = VesperCyan,
                                    unfocusedBorderColor = GlassStroke,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .testTag("smart_router_dropdown"),
                            )
                            ExposedDropdownMenu(
                                expanded = routerMenuExpanded,
                                onDismissRequest = { routerMenuExpanded = false },
                                containerColor = GlassSurfaceElevated,
                            ) {
                                RouterMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(mode.label, color = TextPrimary)
                                                Text(mode.description, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                            }
                                        },
                                        onClick = {
                                            onSelectRouterMode(mode)
                                            routerMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = GlassStroke.copy(alpha = 0.55f))
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.free_models_only),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Smart Router selects only FREE-tagged models",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                )
                            }
                            Switch(
                                checked = preferences.freeModelsOnly,
                                onCheckedChange = onToggleFreeOnly,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = VesperCyan,
                                ),
                                modifier = Modifier.testTag("free_models_only_switch"),
                            )
                        }
                    }
                }

                // --- Voice & Floating Bubble Card ---
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(GlassSurface)
                            .border(1.dp, GlassStroke, RoundedCornerShape(22.dp))
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "LIVE VOICE & OVERLAY",
                            style = MaterialTheme.typography.labelMedium,
                            color = VesperCyan,
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BubbleChart,
                                contentDescription = null,
                                tint = VesperCyan,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.floating_bubble_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.floating_bubble_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                )
                            }
                            Switch(
                                checked = isBubbleRunning,
                                onCheckedChange = { onToggleBubble() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = VesperCyan,
                                ),
                                modifier = Modifier.testTag("floating_bubble_switch"),
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(color = GlassStroke.copy(alpha = 0.55f))
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = VesperCyan,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Speak Voice Replies",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Stream spoken responses via TTS after mic turns",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                )
                            }
                            Switch(
                                checked = preferences.voiceAutoSpeak,
                                onCheckedChange = onToggleAutoSpeak,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = VesperCyan,
                                ),
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Spacer(modifier = Modifier.width(30.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Continuous Hands-Free Loop",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Automatically listen again after Vesper speaks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted,
                                )
                            }
                            Switch(
                                checked = preferences.handsFreeLoop,
                                onCheckedChange = onToggleHandsFree,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianVoid,
                                    checkedTrackColor = VesperCyan,
                                ),
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = GlassStroke.copy(alpha = 0.55f))
                        Spacer(modifier = Modifier.height(12.dp))

                        ExposedDropdownMenuBox(
                            expanded = voiceEngineExpanded,
                            onExpandedChange = { voiceEngineExpanded = it },
                        ) {
                            OutlinedTextField(
                                value = preferences.voiceEngineMode.label,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Voice Engine (STT / TTS / Live WS)") },
                                supportingText = {
                                    Text(
                                        preferences.voiceEngineMode.description,
                                        color = TextMuted,
                                    )
                                },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = voiceEngineExpanded)
                                },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = GlassSurfaceElevated,
                                    unfocusedContainerColor = GlassSurfaceElevated,
                                    focusedBorderColor = VesperCyan,
                                    unfocusedBorderColor = GlassStroke,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .testTag("voice_engine_dropdown"),
                            )
                            ExposedDropdownMenu(
                                expanded = voiceEngineExpanded,
                                onDismissRequest = { voiceEngineExpanded = false },
                                containerColor = GlassSurfaceElevated,
                            ) {
                                com.example.data.model.VoiceEngineMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(mode.label, color = TextPrimary)
                                                Text(
                                                    mode.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = TextMuted,
                                                )
                                            }
                                        },
                                        onClick = {
                                            onSelectVoiceEngineMode(mode)
                                            voiceEngineExpanded = false
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Voice Persona",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            com.example.data.model.VoicePersonas.options.forEach { persona ->
                                val selected = preferences.voicePersona == persona
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (selected) VesperCyanDim else GlassSurfaceElevated)
                                        .border(
                                            1.dp,
                                            if (selected) VesperCyan else GlassStroke,
                                            RoundedCornerShape(50),
                                        )
                                        .clickable { onSelectVoicePersona(persona) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = persona,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) VesperCyan else TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }

                // --- Configured Providers Section ---
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "CONFIGURED PROVIDERS (${orderedList.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        if (orderedList.size > 1) {
                            Text(
                                text = "Long-press drag or arrows",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }
                    }
                }

                if (orderedList.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(GlassSurface)
                                .border(1.dp, GlassStroke, RoundedCornerShape(22.dp))
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "No AI providers configured yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Connect Gemini, OpenAI, Anthropic, Groq, Mistral, OpenRouter, or any local OpenAI-compatible server.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = onAddProvider,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VesperCyan,
                                    contentColor = ObsidianVoid,
                                ),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Provider")
                            }
                        }
                    }
                } else {
                    itemsIndexed(orderedList, key = { _, item -> item.id }) { index, provider ->
                        val isDragging = draggingIndex == index
                        val isPinned = pinnedKeys.contains("${provider.id}::${provider.activeModelId}")

                        ProviderCard(
                            provider = provider,
                            priority = index + 1,
                            isFirst = index == 0,
                            isLast = index == orderedList.lastIndex,
                            isPinned = isPinned,
                            maskedKey = maskedKeyFor(provider.id),
                            modifier = Modifier
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer {
                                    if (isDragging) {
                                        translationY = dragOffsetY
                                        scaleX = 1.02f
                                        scaleY = 1.02f
                                    }
                                }
                                .pointerInput(orderedList.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = index
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            val curIdx = draggingIndex ?: return@detectDragGesturesAfterLongPress
                                            val threshold = 135f
                                            if (dragOffsetY > threshold && curIdx < orderedList.lastIndex) {
                                                val mutable = orderedList.toMutableList()
                                                val moved = mutable.removeAt(curIdx)
                                                mutable.add(curIdx + 1, moved)
                                                orderedList = mutable
                                                draggingIndex = curIdx + 1
                                                dragOffsetY = 0f
                                            } else if (dragOffsetY < -threshold && curIdx > 0) {
                                                val mutable = orderedList.toMutableList()
                                                val moved = mutable.removeAt(curIdx)
                                                mutable.add(curIdx - 1, moved)
                                                orderedList = mutable
                                                draggingIndex = curIdx - 1
                                                dragOffsetY = 0f
                                            }
                                        },
                                        onDragEnd = {
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                            onReorderProviders(orderedList)
                                        },
                                        onDragCancel = {
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                        },
                                    )
                                },
                            onToggleEnabled = { onToggleProviderEnabled(provider.id, it) },
                            onTogglePin = { onTogglePinProvider(provider) },
                            onEdit = { onEditProvider(provider) },
                            onDelete = { deleteTarget = provider },
                            onMoveUp = {
                                if (index > 0) {
                                    val mutable = orderedList.toMutableList()
                                    val moved = mutable.removeAt(index)
                                    mutable.add(index - 1, moved)
                                    orderedList = mutable
                                    onReorderProviders(mutable)
                                }
                            },
                            onMoveDown = {
                                if (index < orderedList.lastIndex) {
                                    val mutable = orderedList.toMutableList()
                                    val moved = mutable.removeAt(index)
                                    mutable.add(index + 1, moved)
                                    orderedList = mutable
                                    onReorderProviders(mutable)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = GlassSurface,
            title = { Text("Delete ${target.name}?", color = TextPrimary) },
            text = {
                Text(
                    "Removes this provider and securely wipes its encrypted API key from Android Keystore.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteProvider(target.id)
                        deleteTarget = null
                    }
                ) { Text("Delete", color = StatusError) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun ProviderCard(
    provider: ProviderConfigEntity,
    priority: Int,
    isFirst: Boolean,
    isLast: Boolean,
    isPinned: Boolean,
    maskedKey: String,
    modifier: Modifier = Modifier,
    onToggleEnabled: (Boolean) -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val statusDotColor = when (provider.isHealthy) {
        true -> StatusHealthy
        false -> StatusError
        null -> StatusAmber
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(GlassSurface)
            .border(
                width = 1.dp,
                color = if (provider.isEnabled) GlassStroke else GlassStroke.copy(alpha = 0.35f),
                shape = RoundedCornerShape(20.dp),
            )
            .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 6.dp)
            .testTag("provider_card_${provider.id}"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Drag to reorder priority",
                tint = TextMuted,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(statusDotColor),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = provider.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (provider.isEnabled) TextPrimary else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Priority $priority",
                style = MaterialTheme.typography.labelSmall,
                color = VesperCyan,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(VesperCyanDim.copy(alpha = 0.75f))
                    .border(1.dp, VesperCyan.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Spacer(modifier = Modifier.weight(1f))
            Switch(
                checked = provider.isEnabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ObsidianVoid,
                    checkedTrackColor = VesperCyan,
                ),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = provider.activeModelId,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = maskedKey,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            if (provider.lastLatencyMs != null) {
                Text(
                    text = "${provider.lastLatencyMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusHealthy,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onMoveUp, enabled = !isFirst) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = stringResource(R.string.cd_move_up),
                    tint = if (!isFirst) TextSecondary else TextMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onMoveDown, enabled = !isLast) {
                Icon(
                    imageVector = Icons.Rounded.ArrowDownward,
                    contentDescription = stringResource(R.string.cd_move_down),
                    tint = if (!isLast) TextSecondary else TextMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = onTogglePin) {
                Icon(
                    imageVector = if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = stringResource(R.string.cd_pin),
                    tint = if (isPinned) VesperCyan else TextSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.cd_edit),
                    tint = TextSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = stringResource(R.string.cd_delete),
                    tint = StatusError.copy(alpha = 0.85f),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}
