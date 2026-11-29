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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.ExternalToolEntity
import com.example.ui.components.BentoTile
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

private data class ExternalToolPreset(
    val label: String,
    val name: String,
    val category: String,
    val binary: String,
    val defaultArgs: String,
    val installCmd: String,
    val skillUrl: String,
    val description: String
)

private val QuickToolPresets = listOf(
    ExternalToolPreset(
        label = "Remotion",
        name = "Remotion Video CLI",
        category = "Video / React",
        binary = "npx",
        defaultArgs = "remotion",
        installCmd = "pkg install -y nodejs-lts && npm install -g @remotion/cli",
        skillUrl = "https://github.com/remotion-dev/skills/blob/main/skills/remotion/SKILL.md",
        description = "Programmatic React video creation & rendering via Termux Node.js."
    ),
    ExternalToolPreset(
        label = "Rea",
        name = "Rea CLI Toolkit",
        category = "AI / CLI",
        binary = "rea",
        defaultArgs = "--help",
        installCmd = "npm install -g rea || pip install rea",
        skillUrl = "",
        description = "External Rea CLI command available to all agents via Termux bridge."
    ),
    ExternalToolPreset(
        label = "Claude Code",
        name = "Claude Code CLI",
        category = "AI / CLI",
        binary = "claude",
        defaultArgs = "--version",
        installCmd = "pkg install -y nodejs-lts && npm install -g @anthropic-ai/claude-code",
        skillUrl = "",
        description = "Anthropic Claude Code CLI executed through Termux loopback bridge."
    ),
    ExternalToolPreset(
        label = "Codex CLI",
        name = "OpenAI Codex CLI",
        category = "AI / CLI",
        binary = "codex",
        defaultArgs = "--version",
        installCmd = "pkg install -y nodejs-lts && npm install -g @openai/codex",
        skillUrl = "",
        description = "Codex CLI runtime inside Termux with Tier 2 user-approved execution."
    ),
    ExternalToolPreset(
        label = "FFmpeg",
        name = "FFmpeg Media CLI",
        category = "Video / Media",
        binary = "ffmpeg",
        defaultArgs = "-version",
        installCmd = "pkg install -y ffmpeg",
        skillUrl = "",
        description = "Media transcoding, frame extraction, and audio/video muxing in Termux."
    )
)

fun LazyListScope.externalToolsListItems(
    externalTools: List<ExternalToolEntity>,
    onOpenAddToolDialog: () -> Unit,
    onProbeAllTools: () -> Unit,
    onInspectTool: (ExternalToolEntity) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onToggleShared: (String, Boolean) -> Unit,
    onDeleteTool: (ExternalToolEntity) -> Unit
) {
    item {
        BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "EXTERNAL CLI TOOLS (TERMUX BRIDGE)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Register or let any agent install Termux CLI tools (Remotion, Rea, FFmpeg, npm/pip/pkg) via Tier 3 approval. Installed tools are automatically shared across all agents & teams.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(NexaSpacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Button(
                    onClick = onOpenAddToolDialog,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("add_external_tool_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Tool", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onProbeAllTools,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("probe_external_tools_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(6.dp))
                    Text("Probe Termux", maxLines = 1)
                }
            }
        }
    }

    if (externalTools.isEmpty()) {
        item {
            EmptyStatePanel(
                icon = Icons.Outlined.Build,
                title = "No External Tools Registered",
                message = "Add Remotion, Rea, FFmpeg, or any Termux npm/python CLI so agents can plan and invoke them.",
                actionLabel = "Add Custom Tool",
                onAction = onOpenAddToolDialog
            )
        }
    } else {
        items(externalTools, key = { it.id }) { tool ->
            val nexaColors = LocalNexaColors.current
            BentoTile(
                accentBorder = if (tool.installedInTermux && tool.enabled) nexaColors.success else if (tool.enabled) MaterialTheme.colorScheme.primary else null,
                onClick = { onInspectTool(tool) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("external_tool_card_${tool.slug}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusChip(
                                label = if (tool.installedInTermux) "Installed" else "Install in Termux",
                                color = if (tool.installedInTermux) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            StatusChip(
                                label = tool.category,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = tool.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "`${tool.binaryCommand} ${tool.defaultArgs}`.trim() · slug: ${tool.slug}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (tool.description.isNotBlank()) {
                            Text(
                                text = tool.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        tool.installedByAgent?.let { agentName ->
                            Text(
                                text = "Installed by $agentName · Shared with all agents",
                                style = MaterialTheme.typography.labelSmall,
                                color = nexaColors.success
                            )
                        }
                    }
                    IconButton(
                        onClick = { onDeleteTool(tool) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${tool.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(NexaSpacing.xs))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Text(
                            text = "Share all agents",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = tool.sharedWithAllAgents,
                            onCheckedChange = { onToggleShared(tool.id, it) }
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = tool.enabled,
                            onCheckedChange = { onToggleEnabled(tool.id, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AddExternalToolDialog(
    onDismiss: () -> Unit,
    onConfirm: (
        name: String,
        category: String,
        binaryCommand: String,
        defaultArgs: String,
        installCommand: String,
        skillUrl: String,
        description: String
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("CLI Tool") }
    var binary by remember { mutableStateOf("") }
    var defaultArgs by remember { mutableStateOf("") }
    var installCmd by remember { mutableStateOf("") }
    var skillUrl by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add External CLI Tool") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Text(
                    text = "Quick presets (tap to pre-fill):",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(QuickToolPresets) { preset ->
                        FilterChip(
                            selected = name == preset.name,
                            onClick = {
                                name = preset.name
                                category = preset.category
                                binary = preset.binary
                                defaultArgs = preset.defaultArgs
                                installCmd = preset.installCmd
                                skillUrl = preset.skillUrl
                                description = preset.description
                            },
                            label = { Text(preset.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Tool Name (e.g. Remotion, Rea)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("external_tool_name_input")
                )
                OutlinedTextField(
                    value = binary,
                    onValueChange = { binary = it },
                    label = { Text("Termux Binary (e.g. npx, rea, ffmpeg)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("external_tool_binary_input")
                )
                OutlinedTextField(
                    value = defaultArgs,
                    onValueChange = { defaultArgs = it },
                    label = { Text("Default Subcommand / Args (e.g. remotion)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = installCmd,
                    onValueChange = { installCmd = it },
                    label = { Text("Termux Install Command") },
                    placeholder = { Text("pkg install -y nodejs-lts && npm i -g ...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = skillUrl,
                    onValueChange = { skillUrl = it },
                    label = { Text("Optional SKILL.md URL (HTTPS/GitHub)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && binary.isNotBlank()) {
                        onConfirm(
                            name.trim(),
                            category.trim(),
                            binary.trim(),
                            defaultArgs.trim(),
                            installCmd.trim(),
                            skillUrl.trim(),
                            description.trim()
                        )
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("confirm_add_external_tool_button")
            ) { Text("Save Tool") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExternalToolDetailBottomSheet(
    tool: ExternalToolEntity,
    onProbeTool: (ExternalToolEntity) -> Unit,
    onDownloadLinkedSkill: (url: String, name: String, category: String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val nexaColors = LocalNexaColors.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NexaSpacing.md)
                .padding(bottom = NexaSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tool.name, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Invoke via chat: mention `${tool.slug}` · binary `${tool.binaryCommand}`",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusChip(
                    label = if (tool.installedInTermux) "Installed" else "Not Probed",
                    color = if (tool.installedInTermux) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            tool.detectedPath?.let { path ->
                Text(
                    text = "Detected in Termux: $path",
                    style = MaterialTheme.typography.labelSmall,
                    color = nexaColors.success
                )
            }

            if (tool.installCommand.isNotBlank()) {
                TerminalOutputBlock(
                    title = "Termux Install Command",
                    stdout = tool.installCommand
                )
                OutlinedButton(
                    onClick = { clipboard.setText(AnnotatedString(tool.installCommand)) },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy Termux Install Command")
                }
            }

            Button(
                onClick = { onProbeTool(tool) },
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(6.dp))
                Text("Verify `${tool.binaryCommand}` via Termux Bridge")
            }

            if (!tool.skillUrl.isNullOrBlank()) {
                OutlinedButton(
                    onClick = {
                        onDownloadLinkedSkill(tool.skillUrl, "${tool.name} Skill", tool.category)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(6.dp))
                    Text("Download & Share Linked SKILL.md")
                }
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Close") }
        }
    }
}
