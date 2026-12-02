package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Api
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.CustomEndpointEntity
import com.example.core.model.ApiProviderFormat
import com.example.execution.api.EndpointTestResult
import com.example.ui.components.BentoTile
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.StatusDotLabel
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

private data class EndpointPresetTemplate(
    val label: String,
    val name: String,
    val format: ApiProviderFormat,
    val baseUrl: String,
    val defaultModel: String
)

private val endpointPresets = listOf(
    EndpointPresetTemplate(
        label = "OpenAI",
        name = "OpenAI Official",
        format = ApiProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o"
    ),
    EndpointPresetTemplate(
        label = "OpenRouter",
        name = "OpenRouter",
        format = ApiProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.5-pro"
    ),
    EndpointPresetTemplate(
        label = "DeepSeek",
        name = "DeepSeek API",
        format = ApiProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat"
    ),
    EndpointPresetTemplate(
        label = "Groq",
        name = "Groq Cloud",
        format = ApiProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile"
    ),
    EndpointPresetTemplate(
        label = "Anthropic",
        name = "Anthropic Claude",
        format = ApiProviderFormat.ANTHROPIC,
        baseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-5"
    ),
    EndpointPresetTemplate(
        label = "Gemini REST",
        name = "Google Gemini API",
        format = ApiProviderFormat.GEMINI,
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash"
    ),
    EndpointPresetTemplate(
        label = "Ollama Local",
        name = "Ollama Loopback",
        format = ApiProviderFormat.OPENAI_COMPATIBLE,
        baseUrl = "http://127.0.0.1:11434/v1",
        defaultModel = "qwen2.5-coder:7b"
    )
)

@Composable
fun CustomApiEndpointsCard(
    endpoints: List<CustomEndpointEntity>,
    discoveredEndpointModels: Map<String, List<String>>,
    testingEndpointId: String?,
    lastTestResult: EndpointTestResult?,
    getKeyPreview: (String) -> String,
    hasApiKey: (String) -> Boolean,
    onSaveEndpoint: (
        existingId: String?,
        name: String,
        providerFormat: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        customHeadersJson: String,
        isDefault: Boolean,
        enabled: Boolean
    ) -> Unit,
    onDeleteEndpoint: (CustomEndpointEntity) -> Unit,
    onSetDefaultEndpoint: (String) -> Unit,
    onToggleEnabled: (CustomEndpointEntity, Boolean) -> Unit,
    onTestEndpoint: (String) -> Unit,
    onTestDraftEndpoint: (
        existingId: String?,
        name: String,
        providerFormat: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        customHeadersJson: String
    ) -> Unit,
    onClearTestResult: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    var showEditDialog by remember { mutableStateOf(false) }
    var editingEndpoint by remember { mutableStateOf<CustomEndpointEntity?>(null) }

    BentoTile(
        highlighted = endpoints.any { it.enabled },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Api,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(NexaIconSize.md)
                )
                Column {
                    Text("Custom AI Endpoints", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "OpenAI-compatible, Anthropic, Gemini REST, Ollama · tanpa Termux bridge",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    editingEndpoint = null
                    onClearTestResult()
                    showEditDialog = true
                },
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("add_custom_endpoint_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Tambah", maxLines = 1)
            }
        }

        Spacer(Modifier.height(NexaSpacing.sm))

        if (endpoints.isEmpty()) {
            Text(
                text = "Belum ada Custom Endpoint. Tambahkan endpoint API (OpenAI, OpenRouter, DeepSeek, Groq, Anthropic, Gemini, atau Ollama 127.0.0.1) lalu pilih runtime 'Custom HTTP API' pada Agent.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            PrecisionSectionGroup {
                endpoints.forEachIndexed { idx, ep ->
                    if (idx > 0) PrecisionHairlineDivider()
                    val format = runCatching { ApiProviderFormat.valueOf(ep.providerFormat) }
                        .getOrDefault(ApiProviderFormat.OPENAI_COMPATIBLE)
                    val keyConfigured = hasApiKey(ep.id)
                    val discoveredCount = discoveredEndpointModels[ep.id]?.size ?: 0
                    val isTesting = testingEndpointId == ep.id

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = ep.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ep.isDefault) {
                                        StatusDotLabel(label = "Default", color = nexaColors.success)
                                    }
                                }
                                Text(
                                    text = "${format.displayName} · ${ep.defaultModel.ifBlank { "no default model" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = ep.baseUrl,
                                    style = MonoCodeStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (keyConfigured) {
                                        "Key: ${getKeyPreview(ep.id)} (Keystore AES-GCM)"
                                    } else {
                                        "Key: Tidak ada (hanya untuk server lokal tanpa auth)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = ep.enabled,
                                onCheckedChange = { onToggleEnabled(ep, it) },
                                modifier = Modifier.testTag("toggle_endpoint_${ep.id}")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onTestEndpoint(ep.id) },
                                enabled = testingEndpointId == null,
                                shape = RoundedCornerShape(NexaRadius.pill),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                    .testTag("test_endpoint_${ep.id}")
                            ) {
                                Icon(
                                    imageVector = if (discoveredCount > 0) Icons.Outlined.CheckCircle else Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = when {
                                        isTesting -> "Testing..."
                                        discoveredCount > 0 -> "Test ($discoveredCount)"
                                        else -> "Test & Models"
                                    },
                                    maxLines = 1
                                )
                            }
                            IconButton(
                                onClick = { onSetDefaultEndpoint(ep.id) },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = NexaTouchTarget.minSize, minHeight = NexaTouchTarget.minSize)
                                    .testTag("default_endpoint_${ep.id}")
                            ) {
                                Icon(
                                    imageVector = if (ep.isDefault) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                                    contentDescription = "Jadikan endpoint default",
                                    tint = if (ep.isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingEndpoint = ep
                                    onClearTestResult()
                                    showEditDialog = true
                                },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = NexaTouchTarget.minSize, minHeight = NexaTouchTarget.minSize)
                                    .testTag("edit_endpoint_${ep.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit endpoint ${ep.name}"
                                )
                            }
                            IconButton(
                                onClick = { onDeleteEndpoint(ep) },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = NexaTouchTarget.minSize, minHeight = NexaTouchTarget.minSize)
                                    .testTag("delete_endpoint_${ep.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Hapus endpoint ${ep.name}",
                                    tint = nexaColors.danger
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        EditCustomEndpointDialog(
            initial = editingEndpoint,
            initialHasKey = editingEndpoint?.let { hasApiKey(it.id) } ?: false,
            discoveredModels = editingEndpoint?.let { discoveredEndpointModels[it.id] }.orEmpty(),
            isTesting = testingEndpointId != null,
            lastTestResult = lastTestResult,
            onTestDraft = { name, format, baseUrl, defaultModel, keyInput, headersJson ->
                onTestDraftEndpoint(editingEndpoint?.id, name, format, baseUrl, defaultModel, keyInput, headersJson)
            },
            onDismiss = { showEditDialog = false },
            onSave = { name, format, baseUrl, defaultModel, keyInput, headersJson, isDefault ->
                onSaveEndpoint(
                    editingEndpoint?.id,
                    name,
                    format,
                    baseUrl,
                    defaultModel,
                    keyInput,
                    headersJson,
                    isDefault,
                    editingEndpoint?.enabled ?: true
                )
                showEditDialog = false
            }
        )
    }
}

@Composable
private fun EditCustomEndpointDialog(
    initial: CustomEndpointEntity?,
    initialHasKey: Boolean,
    discoveredModels: List<String>,
    isTesting: Boolean,
    lastTestResult: EndpointTestResult?,
    onTestDraft: (
        name: String,
        format: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        headersJson: String
    ) -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        format: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        headersJson: String,
        isDefault: Boolean
    ) -> Unit
) {
    val nexaColors = LocalNexaColors.current
    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var format by remember(initial?.id) {
        mutableStateOf(
            initial?.providerFormat?.let { runCatching { ApiProviderFormat.valueOf(it) }.getOrNull() }
                ?: ApiProviderFormat.OPENAI_COMPATIBLE
        )
    }
    var baseUrl by remember(initial?.id) { mutableStateOf(initial?.baseUrl ?: format.defaultBaseUrl) }
    var defaultModel by remember(initial?.id) { mutableStateOf(initial?.defaultModel ?: format.defaultModelPlaceholder) }
    var apiKeyInput by remember(initial?.id) { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var customHeadersJson by remember(initial?.id) {
        mutableStateOf(initial?.customHeadersJson?.takeIf { it.isNotBlank() && it != "{}" }.orEmpty())
    }
    var isDefault by remember(initial?.id) { mutableStateOf(initial?.isDefault ?: false) }

    val availableModels = remember(discoveredModels, lastTestResult) {
        (lastTestResult?.discoveredModels.orEmpty() + discoveredModels).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Custom API Endpoint" else "Edit ${initial.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Text("Preset Provider Cepat:", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(endpointPresets) { preset ->
                        FilterChip(
                            selected = baseUrl.equals(preset.baseUrl, ignoreCase = true) && format == preset.format,
                            onClick = {
                                if (name.isBlank() || endpointPresets.any { it.name == name }) {
                                    name = preset.name
                                }
                                format = preset.format
                                baseUrl = preset.baseUrl
                                defaultModel = preset.defaultModel
                            },
                            label = { Text(preset.label, maxLines = 1) }
                        )
                    }
                }

                Text("Format Protokol API:", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ApiProviderFormat.entries) { candidate ->
                        FilterChip(
                            selected = format == candidate,
                            onClick = {
                                format = candidate
                                if (baseUrl.isBlank() || ApiProviderFormat.entries.any { it.defaultBaseUrl == baseUrl }) {
                                    baseUrl = candidate.defaultBaseUrl
                                }
                                if (defaultModel.isBlank() || ApiProviderFormat.entries.any { it.defaultModelPlaceholder == defaultModel }) {
                                    defaultModel = candidate.defaultModelPlaceholder
                                }
                            },
                            label = { Text(candidate.displayName, maxLines = 1) }
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Endpoint") },
                    placeholder = { Text("Misal: OpenRouter / DeepSeek") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("endpoint_name_input")
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    placeholder = { Text(format.defaultBaseUrl) },
                    singleLine = true,
                    textStyle = MonoCodeStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("endpoint_base_url_input")
                )

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = {
                        Text(
                            if (initialHasKey) "API Key baru (kosongkan = pertahankan key tersimpan)"
                            else "API Key (opsional untuk Ollama lokal)"
                        )
                    },
                    placeholder = { Text("sk-...") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showApiKey = !showApiKey }) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showApiKey) "Sembunyikan API Key" else "Tampilkan API Key"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("endpoint_api_key_input")
                )

                OutlinedTextField(
                    value = defaultModel,
                    onValueChange = { defaultModel = it },
                    label = { Text("Default Model ID") },
                    placeholder = { Text(format.defaultModelPlaceholder) },
                    singleLine = true,
                    textStyle = MonoCodeStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("endpoint_model_input")
                )

                if (availableModels.isNotEmpty()) {
                    Text("Model Terdeteksi (${availableModels.size}):", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableModels.take(30)) { m ->
                            FilterChip(
                                selected = defaultModel.equals(m, ignoreCase = true),
                                onClick = { defaultModel = m },
                                label = { Text(m, maxLines = 1) }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        onTestDraft(name, format, baseUrl, defaultModel, apiKeyInput, customHeadersJson)
                    },
                    enabled = !isTesting && baseUrl.isNotBlank(),
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("test_draft_endpoint_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isTesting) "Menguji koneksi & /models..." else "Test Koneksi & Ambil Daftar Model")
                }

                if (lastTestResult != null) {
                    Text(
                        text = lastTestResult.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (lastTestResult.ok) nexaColors.success else nexaColors.danger
                    )
                }

                OutlinedTextField(
                    value = customHeadersJson,
                    onValueChange = { customHeadersJson = it },
                    label = { Text("Custom Headers JSON (opsional)") },
                    placeholder = { Text("{\"HTTP-Referer\":\"https://nexa.local\"}") },
                    singleLine = true,
                    textStyle = MonoCodeStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("endpoint_headers_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Jadikan Default API Endpoint", style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = isDefault,
                        onCheckedChange = { isDefault = it },
                        modifier = Modifier.testTag("endpoint_default_switch")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name,
                        format,
                        baseUrl,
                        defaultModel,
                        apiKeyInput,
                        customHeadersJson.ifBlank { "{}" },
                        isDefault
                    )
                },
                enabled = name.isNotBlank() && baseUrl.isNotBlank(),
                modifier = Modifier
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("save_custom_endpoint_button")
            ) {
                Text("Simpan Endpoint")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
            ) {
                Text("Batal")
            }
        }
    )
}
