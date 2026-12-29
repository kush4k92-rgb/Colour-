package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PinnedModelEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.model.ModelInfo
import com.example.ui.theme.DeepSlate
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.GlassSurfaceElevated
import com.example.ui.theme.TagFree
import com.example.ui.theme.TagFreeBg
import com.example.ui.theme.TagLive
import com.example.ui.theme.TagLiveBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VesperCyan
import com.example.ui.theme.VesperCyanDim

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSelectorSheet(
    providers: List<ProviderConfigEntity>,
    pinnedModels: List<PinnedModelEntity>,
    activeProviderId: String?,
    activeModelId: String?,
    modelsForProvider: (ProviderConfigEntity) -> List<ModelInfo>,
    onSelectModel: (providerId: String, modelId: String) -> Unit,
    onTogglePin: (ModelInfo) -> Unit,
    onAddProviderClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(if (pinnedModels.isNotEmpty()) 0 else 1) }
    var searchQuery by remember { mutableStateOf("") }

    val pinnedKeys = remember(pinnedModels) {
        pinnedModels.map { "${it.providerId}::${it.modelId}" }.toSet()
    }

    val filteredPinned = remember(pinnedModels, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) pinnedModels
        else pinnedModels.filter {
            it.displayName.lowercase().contains(q) ||
                it.modelId.lowercase().contains(q) ||
                it.providerName.lowercase().contains(q)
        }
    }

    val groupedProviders = remember(providers, searchQuery) {
        val q = searchQuery.trim().lowercase()
        providers.mapNotNull { prov ->
            val models = modelsForProvider(prov).filter { m ->
                q.isEmpty() ||
                    m.displayName.lowercase().contains(q) ||
                    m.id.lowercase().contains(q) ||
                    prov.name.lowercase().contains(q)
            }
            if (models.isEmpty()) null else prov to models
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DeepSlate,
        contentColor = TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.select_model_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        onDismiss()
                        onAddProviderClick()
                    },
                    modifier = Modifier.testTag("model_selector_add_provider"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_add_provider),
                        tint = VesperCyan,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.search_models_hint), color = TextMuted) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary)
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = GlassSurface,
                    unfocusedContainerColor = GlassSurface,
                    focusedBorderColor = VesperCyan,
                    unfocusedBorderColor = GlassStroke,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("model_search_input"),
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Tabs
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = DeepSlate,
                contentColor = VesperCyan,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = VesperCyan,
                    )
                },
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Pinned (${pinnedModels.size})", maxLines = 1) },
                    modifier = Modifier.testTag("model_tab_pinned"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("All Providers (${providers.size})", maxLines = 1) },
                    modifier = Modifier.testTag("model_tab_all"),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                if (selectedTab == 0) {
                    if (filteredPinned.isEmpty()) {
                        item {
                            EmptyModelState(
                                message = if (providers.isEmpty()) {
                                    "No providers added yet. Tap + to connect Gemini, OpenAI, Groq, or a custom endpoint."
                                } else {
                                    "No pinned models yet. Switch to All Providers and tap the pin icon on your favorite models."
                                }
                            )
                        }
                    } else {
                        items(filteredPinned, key = { it.id }) { pinned ->
                            val isSelected = pinned.providerId == activeProviderId && pinned.modelId == activeModelId
                            val modelInfo = ModelInfo(
                                id = pinned.modelId,
                                displayName = pinned.displayName,
                                providerId = pinned.providerId,
                                providerName = pinned.providerName,
                                protocolLabel = pinned.protocolLabel,
                                contextWindow = pinned.contextWindow,
                                isFree = pinned.isFree,
                                isLive = pinned.isLive,
                            )
                            ModelRow(
                                model = modelInfo,
                                isSelected = isSelected,
                                isPinned = true,
                                showProviderName = true,
                                onClick = { onSelectModel(pinned.providerId, pinned.modelId) },
                                onTogglePin = { onTogglePin(modelInfo) },
                            )
                        }
                    }
                } else {
                    if (groupedProviders.isEmpty()) {
                        item {
                            EmptyModelState(
                                message = if (providers.isEmpty()) {
                                    "No providers configured. Tap + above to add your first AI provider."
                                } else {
                                    "No models match \"$searchQuery\"."
                                }
                            )
                        }
                    } else {
                        groupedProviders.forEach { (provider, models) ->
                            item(key = "header_${provider.id}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = provider.name.uppercase(),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextSecondary,
                                    )
                                    val protoBadge = if (provider.providerType == "DIRECT") "DIRECT" else "OPENAI COMPAT"
                                    Text(
                                        text = protoBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VesperCyan,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(VesperCyanDim.copy(alpha = 0.7f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            items(models, key = { "${provider.id}_${it.id}" }) { model ->
                                val isSelected = provider.id == activeProviderId && model.id == activeModelId
                                val isPinned = pinnedKeys.contains("${provider.id}::${model.id}")
                                ModelRow(
                                    model = model,
                                    isSelected = isSelected,
                                    isPinned = isPinned,
                                    showProviderName = false,
                                    onClick = { onSelectModel(provider.id, model.id) },
                                    onTogglePin = { onTogglePin(model) },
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
private fun ModelRow(
    model: ModelInfo,
    isSelected: Boolean,
    isPinned: Boolean,
    showProviderName: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) VesperCyanDim.copy(alpha = 0.55f) else GlassSurface)
            .border(
                width = 1.dp,
                color = if (isSelected) VesperCyan else GlassStroke.copy(alpha = 0.65f),
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = model.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected) VesperCyan else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (model.isFree) {
                    SmallTag("FREE", TagFree, TagFreeBg)
                }
                if (model.isLive) {
                    SmallTag("LIVE", TagLive, TagLiveBg)
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = model.id,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = "${model.contextWindow} ctx",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                if (showProviderName) {
                    Text(
                        text = "• ${model.providerName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VesperCyan.copy(alpha = 0.8f),
                        maxLines = 1,
                    )
                }
            }
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Active model",
                tint = VesperCyan,
                modifier = Modifier
                    .padding(end = 2.dp)
                    .size(20.dp),
            )
        }
        IconButton(onClick = onTogglePin) {
            Icon(
                imageVector = if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                contentDescription = stringResource(R.string.cd_pin),
                tint = if (isPinned) VesperCyan else TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SmallTag(
    label: String,
    fg: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun EmptyModelState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GlassSurfaceElevated.copy(alpha = 0.6f))
            .padding(22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
    }
}
