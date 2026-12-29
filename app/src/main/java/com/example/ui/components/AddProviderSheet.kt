package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.ProviderRegistry
import com.example.data.local.ProviderConfigEntity
import com.example.data.model.ApiProtocol
import com.example.data.model.ModelInfo
import com.example.ui.theme.DeepSlate
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.GlassSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorBg
import com.example.ui.theme.StatusHealthy
import com.example.ui.theme.StatusHealthyBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VesperCyan
import com.example.ui.theme.VesperCyanDim
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProviderSheet(
    editing: ProviderConfigEntity?,
    hasExistingKey: Boolean,
    onTestConnection: suspend (
        tempId: String?,
        name: String,
        providerType: String,
        vendorKey: String,
        protocol: ApiProtocol,
        baseUrl: String,
        modelId: String,
        apiKeyInput: String?,
    ) -> Result<Long>,
    onFetchModels: suspend (
        tempId: String?,
        name: String,
        providerType: String,
        vendorKey: String,
        protocol: ApiProtocol,
        baseUrl: String,
        apiKeyInput: String?,
    ) -> Result<List<ModelInfo>>,
    onSave: (
        existingId: String?,
        name: String,
        providerType: String,
        vendorKey: String,
        protocol: ApiProtocol,
        baseUrl: String,
        activeModelId: String,
        apiKey: String?,
        requiresApiKey: Boolean,
        isHealthy: Boolean?,
        lastLatencyMs: Long?,
        cachedModels: List<ModelInfo>,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    val initialTab = if (editing?.providerType == "CUSTOM") 1 else 0
    var selectedTab by remember { mutableIntStateOf(initialTab) }

    // Direct API state
    val initialPreset = remember(editing) {
        editing?.let { ProviderRegistry.presetFor(it.vendorKey) } ?: ProviderRegistry.directVendors.first()
    }
    var selectedPreset by remember { mutableStateOf(initialPreset) }
    var vendorMenuExpanded by remember { mutableStateOf(false) }

    // Custom API state
    var customName by remember { mutableStateOf(if (editing?.providerType == "CUSTOM") editing.name else "OpenRouter") }
    var selectedProtocol by remember {
        mutableStateOf(
            if (editing?.providerType == "CUSTOM") ApiProtocol.fromId(editing.protocol)
            else ApiProtocol.OPENAI_COMPATIBLE
        )
    }
    var protocolMenuExpanded by remember { mutableStateOf(false) }
    var baseUrl by remember {
        mutableStateOf(
            if (editing?.providerType == "CUSTOM") editing.baseUrl
            else "https://openrouter.ai/api/v1"
        )
    }

    // Shared form state
    var apiKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var modelId by remember {
        mutableStateOf(editing?.activeModelId?.ifBlank { initialPreset.defaultModelId } ?: initialPreset.defaultModelId)
    }
    var modelDropdownExpanded by remember { mutableStateOf(false) }
    var fetchedModels by remember {
        mutableStateOf(
            if (editing != null) {
                ProviderRegistry.deserializeModels(
                    editing.cachedModelsJson,
                    editing.id,
                    editing.name,
                    editing.providerType,
                )
            } else {
                emptyList()
            }
        )
    }

    var isFetching by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusSuccess by remember { mutableStateOf<Boolean?>(null) }
    var lastLatencyMs by remember { mutableStateOf<Long?>(editing?.lastLatencyMs) }

    val autocompleteSuggestions = remember(selectedTab, selectedPreset, fetchedModels, modelId) {
        val baseList = if (fetchedModels.isNotEmpty()) {
            fetchedModels.map { it.id }
        } else if (selectedTab == 0) {
            selectedPreset.curatedModels.map { it.id }
        } else {
            listOf(
                "meta-llama/llama-3.3-70b-instruct:free",
                "google/gemini-2.0-flash-exp:free",
                "deepseek/deepseek-r1:free",
                "gpt-4o-mini",
            )
        }
        val q = modelId.trim().lowercase()
        baseList.filter { q.isEmpty() || it.lowercase().contains(q) }.take(20)
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = GlassSurface,
        unfocusedContainerColor = GlassSurface,
        focusedBorderColor = VesperCyan,
        unfocusedBorderColor = GlassStroke,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DeepSlate,
        contentColor = TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = if (editing == null) "Add Provider" else "Edit ${editing.name}",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            Text(
                text = "API keys are encrypted locally via Android Keystore",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )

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
                    onClick = {
                        selectedTab = 0
                        modelId = selectedPreset.defaultModelId
                        statusText = null
                    },
                    text = { Text("Direct API") },
                    modifier = Modifier.testTag("provider_tab_direct"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        statusText = null
                    },
                    text = { Text("Custom API") },
                    modifier = Modifier.testTag("provider_tab_custom"),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (selectedTab == 0) {
                // Direct API vendor dropdown
                ExposedDropdownMenuBox(
                    expanded = vendorMenuExpanded,
                    onExpandedChange = { vendorMenuExpanded = it },
                ) {
                    OutlinedTextField(
                        value = selectedPreset.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Provider") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = vendorMenuExpanded) },
                        colors = fieldColors,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(
                        expanded = vendorMenuExpanded,
                        onDismissRequest = { vendorMenuExpanded = false },
                        containerColor = GlassSurface,
                    ) {
                        ProviderRegistry.directVendors.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(preset.displayName, color = TextPrimary)
                                        Text(
                                            preset.protocol.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                        )
                                    }
                                },
                                onClick = {
                                    selectedPreset = preset
                                    modelId = preset.defaultModelId
                                    fetchedModels = emptyList()
                                    statusText = null
                                    vendorMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            } else {
                // Custom API quick suggestions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderRegistry.customBaseUrlSuggestions.forEach { (label, url) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (baseUrl == url) VesperCyanDim else GlassSurface
                                )
                                .border(
                                    1.dp,
                                    if (baseUrl == url) VesperCyan else GlassStroke,
                                    RoundedCornerShape(50),
                                )
                                .clickable {
                                    customName = label
                                    baseUrl = url
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (baseUrl == url) VesperCyan else TextSecondary,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Protocol dropdown
                ExposedDropdownMenuBox(
                    expanded = protocolMenuExpanded,
                    onExpandedChange = { protocolMenuExpanded = it },
                ) {
                    OutlinedTextField(
                        value = selectedProtocol.displayName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Protocol") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = protocolMenuExpanded) },
                        colors = fieldColors,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(
                        expanded = protocolMenuExpanded,
                        onDismissRequest = { protocolMenuExpanded = false },
                        containerColor = GlassSurface,
                    ) {
                        ProviderRegistry.customProtocols.forEach { proto ->
                            DropdownMenuItem(
                                text = { Text(proto.displayName, color = TextPrimary) },
                                onClick = {
                                    selectedProtocol = proto
                                    protocolMenuExpanded = false
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    placeholder = { Text("https://openrouter.ai/api/v1", color = TextMuted) },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_base_url_input"),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Encrypted API Key field
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = {
                    Text(
                        when {
                            editing != null && hasExistingKey -> "API Key (leave blank to keep encrypted key)"
                            selectedTab == 1 -> "API Key (Optional for local servers)"
                            else -> "API Key"
                        }
                    )
                },
                placeholder = { Text(stringResource(R.string.api_key_placeholder), color = TextMuted) },
                leadingIcon = {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = VesperCyan, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showKey) "Hide key" else "Show key",
                            tint = TextSecondary,
                        )
                    }
                },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                colors = fieldColors,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("provider_api_key_input"),
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Model ID with Autocomplete + Refresh live models button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = {
                            modelId = it
                            modelDropdownExpanded = true
                        },
                        label = { Text("Model ID") },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_model_id_input"),
                    )
                    DropdownMenu(
                        expanded = modelDropdownExpanded && autocompleteSuggestions.isNotEmpty(),
                        onDismissRequest = { modelDropdownExpanded = false },
                        containerColor = GlassSurface,
                    ) {
                        autocompleteSuggestions.forEach { suggestion ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        suggestion,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextPrimary,
                                    )
                                },
                                onClick = {
                                    modelId = suggestion
                                    modelDropdownExpanded = false
                                },
                            )
                        }
                    }
                }
                IconButton(
                    onClick = {
                        if (isFetching) return@IconButton
                        scope.launch {
                            isFetching = true
                            statusText = "Fetching live models…"
                            statusSuccess = null
                            val type = if (selectedTab == 0) "DIRECT" else "CUSTOM"
                            val provName = if (selectedTab == 0) selectedPreset.displayName else customName.ifBlank { "Custom API" }
                            val vendorKey = if (selectedTab == 0) selectedPreset.vendorKey else "custom"
                            val proto = if (selectedTab == 0) selectedPreset.protocol else selectedProtocol
                            val url = if (selectedTab == 0) selectedPreset.defaultBaseUrl else baseUrl

                            val res = onFetchModels(
                                editing?.id,
                                provName,
                                type,
                                vendorKey,
                                proto,
                                url,
                                apiKey.ifBlank { null },
                            )
                            isFetching = false
                            if (res.isSuccess) {
                                val list = res.getOrThrow()
                                fetchedModels = list
                                if (list.isNotEmpty() && modelId.isBlank()) {
                                    modelId = list.first().id
                                }
                                statusSuccess = true
                                statusText = "Loaded ${list.size} live models"
                                modelDropdownExpanded = true
                            } else {
                                statusSuccess = false
                                statusText = res.exceptionOrNull()?.message ?: "Could not fetch models"
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(GlassSurface)
                        .border(1.dp, GlassStroke, RoundedCornerShape(14.dp))
                        .testTag("refresh_models_button"),
                ) {
                    if (isFetching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = VesperCyan,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh_models),
                            tint = VesperCyan,
                        )
                    }
                }
            }

            if (statusText != null) {
                Spacer(modifier = Modifier.height(10.dp))
                val bg = when (statusSuccess) {
                    true -> StatusHealthyBg
                    false -> StatusErrorBg
                    null -> VesperCyanDim.copy(alpha = 0.45f)
                }
                val fg = when (statusSuccess) {
                    true -> StatusHealthy
                    false -> StatusError
                    null -> VesperCyan
                }
                Text(
                    text = statusText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = fg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Test + Save Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (isTesting) return@OutlinedButton
                        scope.launch {
                            isTesting = true
                            statusText = "Testing connection…"
                            statusSuccess = null
                            val type = if (selectedTab == 0) "DIRECT" else "CUSTOM"
                            val provName = if (selectedTab == 0) selectedPreset.displayName else customName.ifBlank { "Custom API" }
                            val vendorKey = if (selectedTab == 0) selectedPreset.vendorKey else "custom"
                            val proto = if (selectedTab == 0) selectedPreset.protocol else selectedProtocol
                            val url = if (selectedTab == 0) selectedPreset.defaultBaseUrl else baseUrl

                            val res = onTestConnection(
                                editing?.id,
                                provName,
                                type,
                                vendorKey,
                                proto,
                                url,
                                modelId,
                                apiKey.ifBlank { null },
                            )
                            isTesting = false
                            if (res.isSuccess) {
                                val ms = res.getOrThrow()
                                lastLatencyMs = ms
                                statusSuccess = true
                                statusText = "Connected successfully (${ms} ms)"
                            } else {
                                statusSuccess = false
                                statusText = res.exceptionOrNull()?.message ?: "Connection test failed"
                            }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("test_provider_button"),
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = VesperCyan,
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Test", color = VesperCyan)
                }

                Button(
                    onClick = {
                        val type = if (selectedTab == 0) "DIRECT" else "CUSTOM"
                        val provName = if (selectedTab == 0) selectedPreset.displayName else customName.ifBlank { "Custom API" }
                        val vendorKey = if (selectedTab == 0) selectedPreset.vendorKey else "custom"
                        val proto = if (selectedTab == 0) selectedPreset.protocol else selectedProtocol
                        val url = if (selectedTab == 0) selectedPreset.defaultBaseUrl else baseUrl
                        val requiresKey = selectedTab == 0

                        onSave(
                            editing?.id,
                            provName,
                            type,
                            vendorKey,
                            proto,
                            url,
                            modelId.ifBlank { selectedPreset.defaultModelId },
                            apiKey.ifBlank { null },
                            requiresKey,
                            statusSuccess,
                            lastLatencyMs,
                            fetchedModels,
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VesperCyan,
                        contentColor = ObsidianVoid,
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("save_provider_button"),
                ) {
                    Text("Save Provider")
                }
            }
        }
    }
}
