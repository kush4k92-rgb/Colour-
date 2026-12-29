package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ChatMessageEntity
import com.example.data.model.AssistantStatus
import com.example.data.model.AttachmentItem
import com.example.data.model.RouterMode
import com.example.ui.components.StatusPill
import com.example.ui.components.VesperOrb
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceElevated
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusHealthy
import com.example.ui.theme.TagBalanced
import com.example.ui.theme.TagFast
import com.example.ui.theme.TagLive
import com.example.ui.theme.TagLiveBg
import com.example.ui.theme.TagQuality
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VesperCyan
import com.example.ui.theme.VesperCyanDim

@Composable
fun ChatScreen(
    messages: List<ChatMessageEntity>,
    status: AssistantStatus,
    amplitude: Float,
    partialTranscript: String,
    activeVoiceBackend: String,
    routerMode: RouterMode,
    activeModelLabel: String,
    activeModelIsLive: Boolean,
    hasProviders: Boolean,
    isBubbleRunning: Boolean,
    attachment: AttachmentItem?,
    snackbarHostState: SnackbarHostState,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectRouterMode: (RouterMode) -> Unit,
    onToggleBubble: () -> Unit,
    onOpenModelSelector: () -> Unit,
    onOpenAddProvider: () -> Unit,
    onAttachClick: () -> Unit,
    onClearAttachment: () -> Unit,
    onSendMessage: (String) -> Unit,
    onMicClick: () -> Unit,
    onSpeakMessage: (String) -> Unit,
    onCopied: () -> Unit,
) {
    var inputText by remember { mutableStateOf("") }
    var modeMenuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_vesper_backdrop)
    } else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid),
    ) {
        // Subtle generated obsidian + cyan aurora backdrop
        AsyncImage(
            model = R.drawable.img_vesper_backdrop,
            contentDescription = null,
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.58f),
        )

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding(),
                )
            },
            topBar = {
                VesperTopBar(
                    routerMode = routerMode,
                    modeMenuOpen = modeMenuOpen,
                    isBubbleRunning = isBubbleRunning,
                    onModeMenuChange = { modeMenuOpen = it },
                    onSelectMode = {
                        modeMenuOpen = false
                        onSelectRouterMode(it)
                    },
                    onOpenDrawer = onOpenDrawer,
                    onToggleBubble = onToggleBubble,
                    onOpenSettings = onOpenSettings,
                )
            },
            bottomBar = {
                VesperBottomBar(
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    activeModelLabel = activeModelLabel,
                    activeModelIsLive = activeModelIsLive,
                    status = status,
                    attachment = attachment,
                    onAttachClick = onAttachClick,
                    onClearAttachment = onClearAttachment,
                    onOpenModelSelector = onOpenModelSelector,
                    onSend = {
                        val toSend = inputText.trim()
                        if (toSend.isNotEmpty()) {
                            inputText = ""
                            onSendMessage(toSend)
                        }
                    },
                    onMicClick = onMicClick,
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                if (messages.isEmpty()) {
                    // Idle Voice-First Hero State
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        VesperOrb(
                            status = status,
                            amplitude = amplitude,
                            onClick = onMicClick,
                            size = 204.dp,
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        StatusPill(status = status)

                        if (status != AssistantStatus.READY) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = activeVoiceBackend,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }

                        if (partialTranscript.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "\"$partialTranscript\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = VesperCyan,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(modifier = Modifier.height(22.dp))
                        Text(
                            text = stringResource(R.string.greeting_heading),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.greeting_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                        )

                        if (!hasProviders) {
                            Spacer(modifier = Modifier.height(22.dp))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(VesperCyanDim.copy(alpha = 0.72f))
                                    .border(1.dp, VesperCyan.copy(alpha = 0.65f), RoundedCornerShape(50))
                                    .clickable(onClick = onOpenAddProvider)
                                    .padding(horizontal = 18.dp, vertical = 12.dp)
                                    .testTag("empty_add_provider_cta"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = VesperCyan,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.add_provider_prompt),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = VesperCyan,
                                )
                            }
                        }
                    }
                } else {
                    // Active Conversation Thread
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp),
                    ) {
                        // Subtle compact live voice banner when actively listening/speaking/thinking
                        AnimatedVisibility(visible = status != AssistantStatus.READY) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(GlassSurfaceElevated.copy(alpha = 0.88f))
                                    .border(1.dp, VesperCyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StatusPill(status = status)
                                Text(
                                    text = when {
                                        partialTranscript.isNotBlank() -> partialTranscript
                                        status == AssistantStatus.THINKING -> "Routing via ${routerMode.badge}…"
                                        status == AssistantStatus.SPEAKING -> "Speaking via $activeVoiceBackend…"
                                        else -> "Listening via $activeVoiceBackend…"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                MessageBubble(
                                    message = msg,
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(msg.content))
                                        onCopied()
                                    },
                                    onSpeak = { onSpeakMessage(msg.content) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VesperTopBar(
    routerMode: RouterMode,
    modeMenuOpen: Boolean,
    isBubbleRunning: Boolean,
    onModeMenuChange: (Boolean) -> Unit,
    onSelectMode: (RouterMode) -> Unit,
    onOpenDrawer: () -> Unit,
    onToggleBubble: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val modeColor = when (routerMode) {
        RouterMode.FAST -> TagFast
        RouterMode.BALANCED -> TagBalanced
        RouterMode.QUALITY -> TagQuality
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.testTag("open_drawer_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = stringResource(R.string.cd_open_drawer),
                tint = TextPrimary,
            )
        }

        Spacer(modifier = Modifier.width(2.dp))

        Text(
            text = stringResource(R.string.vesper_wordmark),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
        )

        Spacer(modifier = Modifier.width(10.dp))

        // Smart Router Mode Badge / Dropdown
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(modeColor.copy(alpha = 0.14f))
                    .border(1.dp, modeColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .clickable { onModeMenuChange(true) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("router_mode_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = routerMode.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = modeColor,
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = "Change Smart Router mode",
                    tint = modeColor,
                    modifier = Modifier.size(14.dp),
                )
            }

            DropdownMenu(
                expanded = modeMenuOpen,
                onDismissRequest = { onModeMenuChange(false) },
                containerColor = GlassSurface,
            ) {
                RouterMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = mode.label,
                                    color = if (mode == routerMode) VesperCyan else TextPrimary,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = mode.description,
                                    color = TextMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        },
                        onClick = { onSelectMode(mode) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Floating Bubble toggle
        IconButton(
            onClick = onToggleBubble,
            modifier = Modifier.testTag("bubble_toggle_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.BubbleChart,
                contentDescription = stringResource(R.string.cd_bubble_toggle),
                tint = if (isBubbleRunning) VesperCyan else TextSecondary,
            )
        }

        // Settings gear -> AI Hub
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier.testTag("open_settings_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = stringResource(R.string.cd_settings),
                tint = TextPrimary,
            )
        }
    }
}

@Composable
private fun VesperBottomBar(
    inputText: String,
    onInputChange: (String) -> Unit,
    activeModelLabel: String,
    activeModelIsLive: Boolean,
    status: AssistantStatus,
    attachment: AttachmentItem?,
    onAttachClick: () -> Unit,
    onClearAttachment: () -> Unit,
    onOpenModelSelector: () -> Unit,
    onSend: () -> Unit,
    onMicClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        AnimatedVisibility(visible = attachment != null) {
            attachment?.let { item ->
                Row(
                    modifier = Modifier
                        .padding(start = 8.dp, bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GlassSurfaceElevated)
                        .border(1.dp, GlassStroke, RoundedCornerShape(12.dp))
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AttachFile,
                        contentDescription = null,
                        tint = VesperCyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                    IconButton(onClick = onClearAttachment) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove attachment",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        Surface(
            color = GlassSurface.copy(alpha = 0.92f),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, GlassStroke.copy(alpha = 0.85f), RoundedCornerShape(28.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onAttachClick,
                    modifier = Modifier.testTag("attach_file_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AttachFile,
                        contentDescription = stringResource(R.string.cd_attach),
                        tint = TextSecondary,
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 2.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.message_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextMuted,
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = onInputChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                            cursorBrush = SolidColor(VesperCyan),
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_message_input"),
                        )
                    }

                    // Tappable active model selector label directly under text field
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenModelSelector)
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                            .testTag("active_model_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeModelLabel.startsWith("No provider")) StatusAmber else StatusHealthy
                                ),
                        )
                        Text(
                            text = activeModelLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = VesperCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (activeModelIsLive) {
                            Text(
                                text = "LIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = TagLive,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(TagLiveBg)
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Primary Mic or Send circular pill button
                val hasText = inputText.isNotBlank()
                val isVoiceActive = status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isVoiceActive -> StatusError
                                hasText -> VesperCyan
                                else -> VesperCyan
                            }
                        )
                        .clickable {
                            if (hasText) onSend() else onMicClick()
                        }
                        .testTag(if (hasText) "send_message_button" else "mic_voice_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when {
                            isVoiceActive -> Icons.Rounded.Stop
                            hasText -> Icons.AutoMirrored.Rounded.Send
                            else -> Icons.Rounded.Mic
                        },
                        contentDescription = when {
                            isVoiceActive -> stringResource(R.string.cd_stop_voice)
                            hasText -> stringResource(R.string.cd_send)
                            else -> stringResource(R.string.cd_mic)
                        },
                        tint = ObsidianVoid,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessageEntity,
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
) {
    val isUser = message.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 316.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = if (isUser) 20.dp else 6.dp,
                        bottomEnd = if (isUser) 6.dp else 20.dp,
                    )
                )
                .background(
                    when {
                        message.isError -> StatusErrorBg
                        isUser -> VesperCyanDim.copy(alpha = 0.85f)
                        else -> GlassSurface.copy(alpha = 0.92f)
                    }
                )
                .border(
                    width = 1.dp,
                    color = when {
                        message.isError -> StatusError.copy(alpha = 0.5f)
                        isUser -> VesperCyan.copy(alpha = 0.55f)
                        else -> GlassStroke.copy(alpha = 0.7f)
                    },
                    shape = RoundedCornerShape(
                        topStart = 20.dp,
                        topEnd = 20.dp,
                        bottomStart = if (isUser) 20.dp else 6.dp,
                        bottomEnd = if (isUser) 6.dp else 20.dp,
                    ),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (message.isVoice || !message.attachmentName.isNullOrBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 4.dp),
                ) {
                    if (message.isVoice) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Voice message",
                                tint = VesperCyan,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "VOICE",
                                style = MaterialTheme.typography.labelSmall,
                                color = VesperCyan,
                            )
                        }
                    }
                    if (!message.attachmentName.isNullOrBlank()) {
                        Text(
                            text = "📎 ${message.attachmentName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyLarge,
                color = if (message.isError) StatusError else TextPrimary,
            )

            if (!isUser && !message.isError) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = buildString {
                            append(message.providerName ?: "Vesper")
                            if (!message.modelUsed.isNullOrBlank()) append(" · ${message.modelUsed.take(22)}")
                            if (message.latencyMs != null) append(" · ${message.latencyMs}ms")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row {
                        IconButton(onClick = onSpeak) {
                            Icon(
                                imageVector = Icons.Outlined.VolumeUp,
                                contentDescription = stringResource(R.string.cd_speak),
                                tint = TextSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy),
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
