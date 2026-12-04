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
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.database.AgentEntity
import com.example.execution.acp.AcpProtocolScriptTemplates
import com.example.execution.acp.AcpVisualBuilderConfig
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

@Composable
fun AcpProtocolScriptEditorDialog(
    agent: AgentEntity,
    onSaveScript: (AgentEntity, String) -> Unit,
    onTestScript: (AgentEntity, String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val defaultTemplate = remember(agent.runtimeId) {
        AcpProtocolScriptTemplates.defaultScriptForRuntime(agent.runtimeId)
    }
    val initialBuilder = remember(agent.id, agent.customAcpScript, agent.runtimeId) {
        AcpProtocolScriptTemplates.parseBuilderConfigFromScript(agent.customAcpScript, agent.runtimeId)
    }

    // 0 = Mode Mudah (Variabel Langkah-demi-Langkah), 1 = Script Lengkap (Raw Bash)
    var editorModeTab by remember { mutableIntStateOf(0) }

    var useDistroLogin by remember(initialBuilder) { mutableStateOf(initialBuilder.useDistroLogin) }
    var distroCommand by remember(initialBuilder) { mutableStateOf(initialBuilder.distroCommand) }
    var cliBinary by remember(initialBuilder) { mutableStateOf(initialBuilder.cliBinary) }
    var promptFlag by remember(initialBuilder) { mutableStateOf(initialBuilder.promptFlag) }
    var modelFlag by remember(initialBuilder) { mutableStateOf(initialBuilder.modelFlag) }
    var extraArgs by remember(initialBuilder) { mutableStateOf(initialBuilder.extraArgs) }
    var autoCdWorkdir by remember(initialBuilder) { mutableStateOf(initialBuilder.autoCdWorkdir) }

    var scriptDraft by remember(agent.id, agent.customAcpScript, agent.runtimeId) {
        mutableStateOf(agent.customAcpScript.ifBlank { defaultTemplate })
    }
    var isCustomModified by remember(agent.id, agent.customAcpScript) {
        mutableStateOf(agent.customAcpScript.isNotBlank())
    }
    var isTesting by remember { mutableStateOf(false) }
    var testOutput by remember { mutableStateOf<String?>(null) }

    fun syncBuilderToScript() {
        val cfg = AcpVisualBuilderConfig(
            useDistroLogin = useDistroLogin && distroCommand.isNotBlank(),
            distroCommand = if (useDistroLogin) distroCommand else "",
            cliBinary = cliBinary,
            useAcpJsonRpc = promptFlag.trim().equals("acp", ignoreCase = true),
            promptFlag = promptFlag,
            modelFlag = modelFlag,
            extraArgs = extraArgs,
            autoCdWorkdir = autoCdWorkdir
        )
        scriptDraft = AcpProtocolScriptTemplates.generateScriptFromBuilder(cfg)
        isCustomModified = true
    }

    fun applyBuilderConfig(cfg: AcpVisualBuilderConfig) {
        useDistroLogin = cfg.useDistroLogin
        distroCommand = cfg.distroCommand
        cliBinary = cfg.cliBinary
        promptFlag = cfg.promptFlag
        modelFlag = cfg.modelFlag
        extraArgs = cfg.extraArgs
        autoCdWorkdir = cfg.autoCdWorkdir
        scriptDraft = AcpProtocolScriptTemplates.generateScriptFromBuilder(cfg)
        isCustomModified = true
    }

    val currentBuilderConfig = remember(
        useDistroLogin,
        distroCommand,
        cliBinary,
        promptFlag,
        modelFlag,
        extraArgs,
        autoCdWorkdir
    ) {
        AcpVisualBuilderConfig(
            useDistroLogin = useDistroLogin && distroCommand.isNotBlank(),
            distroCommand = if (useDistroLogin) distroCommand else "",
            cliBinary = cliBinary,
            useAcpJsonRpc = promptFlag.trim().equals("acp", ignoreCase = true),
            promptFlag = promptFlag,
            modelFlag = modelFlag,
            extraArgs = extraArgs,
            autoCdWorkdir = autoCdWorkdir
        )
    }

    val liveCommandPreview = remember(currentBuilderConfig) {
        AcpProtocolScriptTemplates.buildCommandPreviewSummary(currentBuilderConfig)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (editorModeTab == 0) Icons.Outlined.Tune else Icons.Outlined.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Editor Protocol ACP / CLI",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${agent.name} · ${agent.runtimeId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                SegmentedCapsuleBar(
                    labels = listOf("Mode Mudah (Variabel)", "Script Lengkap"),
                    selectedIndex = editorModeTab,
                    onSelect = { nextTab ->
                        if (nextTab == 0) {
                            val parsed = AcpProtocolScriptTemplates.parseBuilderConfigFromScript(scriptDraft, agent.runtimeId)
                            useDistroLogin = parsed.useDistroLogin
                            distroCommand = parsed.distroCommand
                            cliBinary = parsed.cliBinary
                            promptFlag = parsed.promptFlag
                            modelFlag = parsed.modelFlag
                            extraArgs = parsed.extraArgs
                            autoCdWorkdir = parsed.autoCdWorkdir
                        }
                        editorModeTab = nextTab
                    },
                    tagPrefix = "acp_editor_mode_tab"
                )

                // Preset Quick Chips
                Text(
                    text = "Preset Cepat:",
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AcpProtocolScriptTemplates.allPresets, key = { it.id }) { preset ->
                        FilterChip(
                            selected = scriptDraft.trim() == preset.script.trim(),
                            onClick = {
                                if (preset.builderConfig != null) {
                                    applyBuilderConfig(preset.builderConfig)
                                } else {
                                    scriptDraft = preset.script
                                    isCustomModified = true
                                    editorModeTab = 1
                                }
                            },
                            label = { Text(preset.title) },
                            modifier = Modifier.testTag("acp_preset_chip_${preset.id}")
                        )
                    }
                }

                if (editorModeTab == 0) {
                    // STEP 1: Masuk Distro Linux (Opsional)
                    Surface(
                        shape = RoundedCornerShape(NexaRadius.md),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(NexaSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "1. Masuk Distro Debian / Linux (Opsional)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (useDistroLogin) "Aktif: perintah CLI dijalankan di dalam proot-distro"
                                        else "Nonaktif: dijalankan langsung di Termux Native",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = useDistroLogin,
                                    onCheckedChange = { enabled ->
                                        useDistroLogin = enabled
                                        if (enabled && distroCommand.isBlank()) {
                                            distroCommand = "proot-distro login debian --shared-tmp --"
                                        }
                                        syncBuilderToScript()
                                    },
                                    modifier = Modifier.testTag("acp_var_use_distro_switch")
                                )
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AcpProtocolScriptTemplates.distroOptions) { (label, cmd) ->
                                    val isSelected = if (cmd.isBlank()) !useDistroLogin else (useDistroLogin && distroCommand.trim() == cmd)
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            if (cmd.isBlank()) {
                                                useDistroLogin = false
                                            } else {
                                                useDistroLogin = true
                                                distroCommand = cmd
                                            }
                                            syncBuilderToScript()
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }

                            if (useDistroLogin) {
                                OutlinedTextField(
                                    value = distroCommand,
                                    onValueChange = {
                                        distroCommand = it
                                        syncBuilderToScript()
                                    },
                                    label = { Text("Kode Masuk Distro (contoh: proot-distro login debian --)") },
                                    singleLine = true,
                                    textStyle = MonoCodeStyle,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("acp_var_distro_input")
                                )
                            }
                        }
                    }

                    // STEP 2: Perintah Masuk CLI (agy / opencode / dll)
                    Surface(
                        shape = RoundedCornerShape(NexaRadius.md),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(NexaSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "2. Perintah Masuk CLI (agy / opencode / dll)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AcpProtocolScriptTemplates.cliBinaryOptions) { (label, bin) ->
                                    FilterChip(
                                        selected = cliBinary.trim() == bin,
                                        onClick = {
                                            cliBinary = bin
                                            if (bin == "opencode run" && promptFlag == "-p") {
                                                promptFlag = ""
                                            } else if (bin == "agy" && promptFlag.isBlank()) {
                                                promptFlag = "-p"
                                            }
                                            syncBuilderToScript()
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = cliBinary,
                                onValueChange = {
                                    cliBinary = it
                                    syncBuilderToScript()
                                },
                                label = { Text("Nama Binary / Perintah CLI (contoh: agy atau opencode run)") },
                                singleLine = true,
                                textStyle = MonoCodeStyle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("acp_var_cli_input")
                            )
                        }
                    }

                    // STEP 3: Argumen / Flag Prompt (-p / --prompt / positional / acp)
                    Surface(
                        shape = RoundedCornerShape(NexaRadius.md),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(NexaSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "3. Flag / Cara Kirim Prompt (-p / -- / acp)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Pilih flag sebelum prompt (misal `-p` untuk `agy -p \"prompt\"`, atau kosongkan untuk `opencode run \"prompt\"`):",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AcpProtocolScriptTemplates.promptFlagOptions) { (label, flag) ->
                                    FilterChip(
                                        selected = promptFlag.trim() == flag,
                                        onClick = {
                                            promptFlag = flag
                                            syncBuilderToScript()
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = promptFlag,
                                onValueChange = {
                                    promptFlag = it
                                    syncBuilderToScript()
                                },
                                label = { Text("Flag Prompt (misal: -p, --prompt, acp, atau kosongkan)") },
                                singleLine = true,
                                textStyle = MonoCodeStyle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("acp_var_prompt_flag_input")
                            )
                        }
                    }

                    // STEP 4: Flag Model & Argumen Tambahan (Opsional)
                    Surface(
                        shape = RoundedCornerShape(NexaRadius.md),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(NexaSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "4. Flag Model & Argumen Tambahan (Opsional)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AcpProtocolScriptTemplates.modelFlagOptions) { (label, mFlag) ->
                                    FilterChip(
                                        selected = modelFlag.trim() == mFlag,
                                        onClick = {
                                            modelFlag = mFlag
                                            syncBuilderToScript()
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedTextField(
                                    value = modelFlag,
                                    onValueChange = {
                                        modelFlag = it
                                        syncBuilderToScript()
                                    },
                                    label = { Text("Flag Model (-m)") },
                                    singleLine = true,
                                    textStyle = MonoCodeStyle,
                                    modifier = Modifier
                                        .weight(0.45f)
                                        .testTag("acp_var_model_flag_input")
                                )
                                OutlinedTextField(
                                    value = extraArgs,
                                    onValueChange = {
                                        extraArgs = it
                                        syncBuilderToScript()
                                    },
                                    label = { Text("Flag Ekstra (opsional)") },
                                    placeholder = { Text("--yes") },
                                    singleLine = true,
                                    textStyle = MonoCodeStyle,
                                    modifier = Modifier
                                        .weight(0.55f)
                                        .testTag("acp_var_extra_args_input")
                                )
                            }
                        }
                    }

                    // Live Generated Command Preview Box
                    Surface(
                        shape = RoundedCornerShape(NexaRadius.sm),
                        color = nexaColors.terminalBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(NexaSpacing.sm),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Terminal,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Preview Perintah yang Dijalankan:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = "$ $liveCommandPreview",
                                style = MonoCodeStyle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else {
                    // Mode 1: Raw Full Script Editor with clickable variable insert chips
                    Text(
                        text = "Klik tombol variabel di bawah untuk menyisipkan ke dalam script:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val quickInsertSnippets = listOf(
                        "Masuk Debian" to "proot-distro login debian --shared-tmp -- ",
                        "CLI agy" to "agy ",
                        "CLI opencode" to "opencode run ",
                        "Prompt ({{PROMPT}})" to "-p \"{{PROMPT}}\" ",
                        "Model ({{MODEL}})" to "-m \"{{MODEL}}\" ",
                        "Folder ({{WORKDIR}})" to "cd \"{{WORKDIR}}\" && "
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickInsertSnippets) { (chipLabel, snippet) ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    scriptDraft = if (scriptDraft.isBlank()) snippet else "$scriptDraft\n$snippet"
                                    isCustomModified = true
                                },
                                label = { Text("+ $chipLabel") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = scriptDraft,
                        onValueChange = {
                            scriptDraft = it
                            isCustomModified = true
                        },
                        label = {
                            Text(
                                if (isCustomModified) "Script Protocol ACP (Kustom Aktif)"
                                else "Script Protocol ACP (Default Runtime)"
                            )
                        },
                        textStyle = MonoCodeStyle,
                        minLines = 8,
                        maxLines = 15,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("acp_protocol_script_input")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            isTesting = true
                            testOutput = "Menjalankan tes perintah di Termux Bridge..."
                            onTestScript(agent, scriptDraft) { report ->
                                isTesting = false
                                testOutput = report
                            }
                        },
                        enabled = !isTesting,
                        shape = RoundedCornerShape(NexaRadius.md),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("acp_test_script_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Tes Script ACP",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isTesting) "Menguji..." else "Tes di Termux")
                    }

                    OutlinedButton(
                        onClick = {
                            val defBuilder = AcpProtocolScriptTemplates.defaultBuilderConfigForRuntime(agent.runtimeId)
                            useDistroLogin = defBuilder.useDistroLogin
                            distroCommand = defBuilder.distroCommand
                            cliBinary = defBuilder.cliBinary
                            promptFlag = defBuilder.promptFlag
                            modelFlag = defBuilder.modelFlag
                            extraArgs = defBuilder.extraArgs
                            autoCdWorkdir = defBuilder.autoCdWorkdir
                            scriptDraft = defaultTemplate
                            isCustomModified = false
                            onSaveScript(agent, "")
                        },
                        shape = RoundedCornerShape(NexaRadius.md),
                        modifier = Modifier
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("acp_reset_script_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestartAlt,
                            contentDescription = "Reset Default",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Reset Default")
                    }
                }

                testOutput?.let { out ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Hasil Tes Eksekusi Termux:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Surface(
                        shape = RoundedCornerShape(NexaRadius.sm),
                        color = nexaColors.terminalBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = out,
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(NexaSpacing.xs)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val toSave = if (scriptDraft.trim() == defaultTemplate.trim() && !isCustomModified) {
                        ""
                    } else {
                        scriptDraft.trim()
                    }
                    onSaveScript(agent, toSave)
                    onDismiss()
                },
                modifier = Modifier.testTag("acp_save_script_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Save,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Simpan Protocol")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
