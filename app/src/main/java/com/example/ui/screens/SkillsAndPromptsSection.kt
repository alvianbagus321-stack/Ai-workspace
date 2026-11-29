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
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.AgentSkillEntity
import com.example.core.database.PromptInstructionEntity
import com.example.core.model.PromptScope
import com.example.core.model.SkillSourceType
import com.example.ui.components.BentoTile
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

fun LazyListScope.sharedSkillsListItems(
    skills: List<AgentSkillEntity>,
    onOpenDownloadDialog: () -> Unit,
    onOpenCreateSkillDialog: () -> Unit,
    onInspectSkill: (AgentSkillEntity) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onToggleShared: (String, Boolean) -> Unit,
    onDeleteSkill: (AgentSkillEntity) -> Unit
) {
    item {
        BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "SHARED CROSS-AGENT SKILL POOL",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Agents can download declarative SKILL.md specs over HTTPS (with Tier 2 approval) and share them across all teams automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(NexaSpacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Button(
                    onClick = onOpenDownloadDialog,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("download_skill_url_button")
                ) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(6.dp))
                    Text("Download URL", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenCreateSkillDialog,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("add_custom_skill_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(6.dp))
                    Text("Custom Skill", maxLines = 1)
                }
            }
        }
    }

    if (skills.isEmpty()) {
        item {
            EmptyStatePanel(
                icon = Icons.Outlined.Extension,
                title = "No Shared Skills Yet",
                message = "Download a Markdown skill from GitHub/HTTPS or author your own reusable agent instructions.",
                actionLabel = "Add Custom Skill",
                onAction = onOpenCreateSkillDialog
            )
        }
    } else {
        items(skills, key = { it.id }) { skill ->
            val nexaColors = LocalNexaColors.current
            val sourceLabel = runCatching { SkillSourceType.valueOf(skill.sourceType).label }
                .getOrDefault(skill.sourceType)

            BentoTile(
                accentBorder = if (skill.enabled && skill.sharedWithAllAgents) MaterialTheme.colorScheme.primary else null,
                onClick = { onInspectSkill(skill) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("skill_card_${skill.slug}")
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
                                label = sourceLabel,
                                color = if (skill.sourceType == SkillSourceType.DOWNLOADED_URL.name) {
                                    nexaColors.info
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            StatusChip(
                                label = if (skill.sharedWithAllAgents) "Shared · All Agents" else "Private",
                                color = if (skill.sharedWithAllAgents) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = skill.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = skill.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        skill.installedByAgent?.let { agentName ->
                            Text(
                                text = "Installed by $agentName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = { onDeleteSkill(skill) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${skill.name}",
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
                            checked = skill.sharedWithAllAgents,
                            onCheckedChange = { onToggleShared(skill.id, it) },
                            modifier = Modifier.testTag("skill_share_switch_${skill.slug}")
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
                            checked = skill.enabled,
                            onCheckedChange = { onToggleEnabled(skill.id, it) },
                            modifier = Modifier.testTag("skill_enable_switch_${skill.slug}")
                        )
                    }
                }
            }
        }
    }
}

fun LazyListScope.promptInstructionsListItems(
    instructions: List<PromptInstructionEntity>,
    onOpenCreatePromptDialog: () -> Unit,
    onEditPrompt: (PromptInstructionEntity) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onToggleShared: (String, Boolean) -> Unit,
    onDeletePrompt: (String) -> Unit
) {
    item {
        BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "SYSTEM PROMPT INSTRUCTIONS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Define persistent rules injected into Coordinator plans and worker runs across Global, Team, or Workspace scopes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(NexaSpacing.sm))
            Button(
                onClick = onOpenCreatePromptDialog,
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("add_prompt_instruction_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(6.dp))
                Text("Add Prompt Instruction")
            }
        }
    }

    if (instructions.isEmpty()) {
        item {
            EmptyStatePanel(
                icon = Icons.Outlined.Description,
                title = "No Prompt Instructions",
                message = "Add reusable system rules that all agents follow automatically on every run.",
                actionLabel = "Add Instruction",
                onAction = onOpenCreatePromptDialog
            )
        }
    } else {
        items(instructions, key = { it.id }) { item ->
            val nexaColors = LocalNexaColors.current
            val scopeLabel = runCatching { PromptScope.valueOf(item.scope).label }.getOrDefault(item.scope)

            BentoTile(
                accentBorder = if (item.enabled) MaterialTheme.colorScheme.primary else null,
                onClick = { onEditPrompt(item) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("prompt_card_${item.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusChip(label = scopeLabel, color = MaterialTheme.colorScheme.primary)
                            if (item.sharedWithAllAgents) {
                                StatusChip(label = "Shared", color = nexaColors.success)
                            }
                        }
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = item.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onDeletePrompt(item.id) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${item.title}",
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
                        Text(
                            text = "Shared",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = item.sharedWithAllAgents,
                            onCheckedChange = { onToggleShared(item.id, it) }
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Enabled",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = item.enabled,
                            onCheckedChange = { onToggleEnabled(item.id, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadSkillUrlDialog(
    onDismiss: () -> Unit,
    onConfirm: (url: String, optionalName: String, category: String) -> Unit
) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Downloaded") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download Shared Skill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                Text(
                    text = "Paste an HTTPS or GitHub SKILL.md URL. Downloaded skills are stored safely as Markdown and shared with all agents.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("HTTPS / GitHub SKILL.md URL") },
                    placeholder = { Text("https://github.com/.../SKILL.md") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_skill_url_input")
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Display Name (optional)") },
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onConfirm(url.trim(), name.trim(), category.trim())
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("confirm_download_skill_button")
            ) { Text("Download") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CreateCustomSkillDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, category: String, description: String, markdown: String, shared: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Workflow") }
    var description by remember { mutableStateOf("") }
    var markdown by remember { mutableStateOf("# Skill Instructions\n- ") }
    var shared by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Custom Skill") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Skill Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_skill_name_input")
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
                    label = { Text("Short Summary") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = markdown,
                    onValueChange = { markdown = it },
                    label = { Text("Skill Markdown Body") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_skill_body_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Share with all agents & teams", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = shared, onCheckedChange = { shared = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && markdown.isNotBlank()) {
                        onConfirm(name, category, description, markdown, shared)
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("confirm_custom_skill_button")
            ) { Text("Save Skill") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EditPromptInstructionDialog(
    initial: PromptInstructionEntity?,
    onDismiss: () -> Unit,
    onConfirm: (id: String?, title: String, scope: PromptScope, content: String, shared: Boolean) -> Unit
) {
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var scope by remember(initial) {
        mutableStateOf(
            initial?.scope?.let { runCatching { PromptScope.valueOf(it) }.getOrNull() } ?: PromptScope.GLOBAL
        )
    }
    var content by remember(initial) { mutableStateOf(initial?.content.orEmpty()) }
    var shared by remember(initial) { mutableStateOf(initial?.sharedWithAllAgents ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Prompt Instruction" else "Edit Prompt Instruction") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Instruction Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("prompt_title_input")
                )
                Text("Scope", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PromptScope.entries) { s ->
                        FilterChip(
                            selected = s == scope,
                            onClick = { scope = s },
                            label = { Text(s.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("System Prompt Instruction") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("prompt_content_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Apply to all agents", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = shared, onCheckedChange = { shared = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() && content.isNotBlank()) {
                        onConfirm(initial?.id, title, scope, content, shared)
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("confirm_prompt_instruction_button")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillDetailBottomSheet(
    skill: AgentSkillEntity,
    onDismiss: () -> Unit
) {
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
            Text(skill.name, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "${skill.category} · ${if (skill.sharedWithAllAgents) "Shared across all agents" else "Private"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            skill.sourceUrl?.let { src ->
                Text(
                    text = "Source: $src",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            skill.localFilePath?.let { path ->
                Text(
                    text = "Shared disk mirror: $path",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TerminalOutputBlock(
                title = "${skill.slug}.md",
                stdout = skill.contentMarkdown
            )
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
            ) { Text("Close") }
        }
    }
}
