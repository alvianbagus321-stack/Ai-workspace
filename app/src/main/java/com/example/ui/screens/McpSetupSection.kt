package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.ExternalToolEntity
import com.example.ui.components.BentoTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

data class McpServerTemplate(
    val slug: String,
    val name: String,
    val badge: String,
    val command: String,
    val args: String,
    val installCommand: String,
    val envKeyName: String? = null,
    val envKeyHint: String = "",
    val description: String,
    val samplePrompt: String
)

val BuiltInMcpTemplates: List<McpServerTemplate> = listOf(
    McpServerTemplate(
        slug = "canva-mcp",
        name = "Canva Design MCP",
        badge = "Design & Visual",
        command = "npx",
        args = "-y @canva/cli@latest mcp",
        installCommand = "pkg install -y nodejs-lts && npm install -g @canva/cli",
        envKeyName = "CANVA_API_TOKEN",
        envKeyHint = "Opsional: Token Canva Connect API (kosongkan jika login via CLI)",
        description = "Buat & edit desain Canva, slide presentasi, poster, dan ekspor aset visual langsung lewat perintah chat agent.",
        samplePrompt = "Gunakan MCP Canva (canva-mcp) di project ini untuk menyiapkan konsep desain visual & memeriksa status tool."
    ),
    McpServerTemplate(
        slug = "github-mcp",
        name = "GitHub Repository MCP",
        badge = "Git & PRs",
        command = "npx",
        args = "-y @modelcontextprotocol/server-github",
        installCommand = "pkg install -y nodejs-lts && npm install -g @modelcontextprotocol/server-github",
        envKeyName = "GITHUB_PERSONAL_ACCESS_TOKEN",
        envKeyHint = "Personal Access Token GitHub (ghp_...)",
        description = "Kelola repo GitHub, baca/buat Pull Request, Issue, push branch, dan cari kode langsung dari chat agent.",
        samplePrompt = "Gunakan MCP GitHub (github-mcp) untuk memeriksa status repository dan daftar branch/issue project ini."
    ),
    McpServerTemplate(
        slug = "filesystem-mcp",
        name = "Project Filesystem MCP",
        badge = "Local Folder",
        command = "npx",
        args = "-y @modelcontextprotocol/server-filesystem .",
        installCommand = "pkg install -y nodejs-lts && npm install -g @modelcontextprotocol/server-filesystem",
        envKeyName = null,
        description = "Memberikan akses MCP baca/tulis terstruktur ke direktori project yang sedang dipilih.",
        samplePrompt = "Gunakan MCP Filesystem (filesystem-mcp) untuk membaca struktur file di direktori project ini."
    ),
    McpServerTemplate(
        slug = "git-mcp",
        name = "Git & Worktree MCP",
        badge = "Version Control",
        command = "npx",
        args = "-y @cyanheads/git-mcp-server",
        installCommand = "pkg install -y git nodejs-lts && npm install -g @cyanheads/git-mcp-server",
        envKeyName = null,
        description = "Operasi Git lengkap (status, diff, log, commit, branch, dan worktree multi-agent) di folder project.",
        samplePrompt = "Gunakan MCP Git (git-mcp) untuk memeriksa git status dan diff terakhir di project ini."
    ),
    McpServerTemplate(
        slug = "fetch-mcp",
        name = "Web Fetch & Docs MCP",
        badge = "Web & API",
        command = "npx",
        args = "-y @modelcontextprotocol/server-fetch",
        installCommand = "pkg install -y nodejs-lts",
        envKeyName = null,
        description = "Mengambil dokumentasi web, referensi library, dan membaca halaman URL menjadi Markdown untuk agent.",
        samplePrompt = "Gunakan MCP Fetch (fetch-mcp) untuk merangkum dokumentasi yang dibutuhkan project ini."
    ),
    McpServerTemplate(
        slug = "playwright-mcp",
        name = "Playwright Browser MCP",
        badge = "Browser Automation",
        command = "npx",
        args = "-y @playwright/mcp@latest",
        installCommand = "pkg install -y nodejs-lts && npm install -g @playwright/mcp",
        envKeyName = null,
        description = "Otomasi browser, inspeksi elemen web, screenshot halaman, dan testing UI otomatis.",
        samplePrompt = "Gunakan MCP Playwright (playwright-mcp) untuk memeriksa konfigurasi otomasi web di project ini."
    ),
    McpServerTemplate(
        slug = "memory-mcp",
        name = "Knowledge Memory MCP",
        badge = "Long-Term Memory",
        command = "npx",
        args = "-y @modelcontextprotocol/server-memory",
        installCommand = "pkg install -y nodejs-lts && npm install -g @modelcontextprotocol/server-memory",
        envKeyName = null,
        description = "Menyimpan catatan arsitektur & konteks jangka panjang agar agent selalu ingat detail project lintas sesi chat.",
        samplePrompt = "Gunakan MCP Memory (memory-mcp) untuk menyimpan ringkasan arsitektur project ini."
    ),
    McpServerTemplate(
        slug = "postgres-mcp",
        name = "Postgres / Supabase MCP",
        badge = "Database",
        command = "npx",
        args = "-y @modelcontextprotocol/server-postgres",
        installCommand = "pkg install -y nodejs-lts && npm install -g @modelcontextprotocol/server-postgres",
        envKeyName = "POSTGRES_CONNECTION_STRING",
        envKeyHint = "postgresql://user:pass@host:5432/db",
        description = "Inspeksi skema tabel database dan bantu agent membuat query SQL yang akurat.",
        samplePrompt = "Gunakan MCP Postgres (postgres-mcp) untuk memeriksa konfigurasi skema database project."
    )
)

@Composable
fun WorkspaceMcpTab(
    workspaceName: String,
    workspaceRootPath: String,
    externalTools: List<ExternalToolEntity>,
    onInstallMcpTemplate: (template: McpServerTemplate, apiToken: String) -> Unit,
    onAddCustomMcp: (name: String, binary: String, args: String, envVar: String, description: String) -> Unit,
    onToggleToolEnabled: (String, Boolean) -> Unit,
    onDeleteTool: (ExternalToolEntity) -> Unit,
    onUseMcpInChat: (String) -> Unit
) {
    var configuringTemplate by remember { mutableStateOf<McpServerTemplate?>(null) }
    var showCustomMcpDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
    ) {
        mcpSetupLazyItems(
            workspaceName = workspaceName,
            workspaceRootPath = workspaceRootPath,
            externalTools = externalTools,
            onSelectTemplate = { template ->
                if (template.envKeyName == null) {
                    onInstallMcpTemplate(template, "")
                } else {
                    configuringTemplate = template
                }
            },
            onConfigureTemplate = { configuringTemplate = it },
            onOpenCustomMcpDialog = { showCustomMcpDialog = true },
            onToggleToolEnabled = onToggleToolEnabled,
            onDeleteTool = onDeleteTool,
            onUseMcpInChat = onUseMcpInChat
        )
    }

    configuringTemplate?.let { template ->
        ConfigureMcpTemplateDialog(
            template = template,
            workspaceName = workspaceName,
            onDismiss = { configuringTemplate = null },
            onConfirm = { token ->
                onInstallMcpTemplate(template, token)
                configuringTemplate = null
            }
        )
    }

    if (showCustomMcpDialog) {
        AddCustomMcpDialog(
            onDismiss = { showCustomMcpDialog = false },
            onConfirm = { name, binary, args, envVar, desc ->
                onAddCustomMcp(name, binary, args, envVar, desc)
                showCustomMcpDialog = false
            }
        )
    }
}

fun LazyListScope.mcpSetupLazyItems(
    workspaceName: String,
    workspaceRootPath: String,
    externalTools: List<ExternalToolEntity>,
    onSelectTemplate: (McpServerTemplate) -> Unit,
    onConfigureTemplate: (McpServerTemplate) -> Unit,
    onOpenCustomMcpDialog: () -> Unit,
    onToggleToolEnabled: (String, Boolean) -> Unit,
    onDeleteTool: (ExternalToolEntity) -> Unit,
    onUseMcpInChat: (String) -> Unit
) {
    val mcpTools = externalTools.filter {
        it.category.contains("MCP", ignoreCase = true) || it.slug.endsWith("-mcp")
    }
    val installedSlugs = mcpTools.map { it.slug }.toSet()

    item {
        BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "1-TAP MCP SERVER SETUP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Template MCP: Canva, GitHub & Lainnya",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                StatusChip(
                    label = "${mcpTools.count { it.enabled }} Aktif",
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pilih template MCP di bawah untuk langsung memasang file konfigurasi `mcp.json` ke direktori project '$workspaceName' ($workspaceRootPath) dan membagikannya ke semua Agent di Chat.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(NexaSpacing.sm))
            OutlinedButton(
                onClick = onOpenCustomMcpDialog,
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("add_custom_mcp_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(6.dp))
                Text("Tambah Custom MCP Server")
            }
        }
    }

    item {
        SectionHeader(
            title = "Template MCP Siap Pakai",
            subtitle = "Ketuk 'Pasang MCP' untuk mengaktifkan di project ini"
        )
    }

    items(BuiltInMcpTemplates, key = { "tpl_${it.slug}" }) { template ->
        val nexaColors = LocalNexaColors.current
        val existingTool = mcpTools.firstOrNull { it.slug == template.slug }
        val isInstalled = existingTool != null && existingTool.enabled

        BentoTile(
            highlighted = isInstalled,
            accentBorder = if (isInstalled) nexaColors.success else null,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mcp_template_${template.slug}")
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
                            label = if (isInstalled) "Terpasang di Project" else template.badge,
                            color = if (isInstalled) nexaColors.success else MaterialTheme.colorScheme.primary
                        )
                        if (template.envKeyName != null) {
                            StatusChip(
                                label = "Token / Auth",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = template.name,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${template.command} ${template.args}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = template.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(NexaSpacing.sm))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Button(
                    onClick = { onSelectTemplate(template) },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("install_mcp_${template.slug}")
                ) {
                    Icon(
                        imageVector = if (isInstalled) Icons.Outlined.Check else Icons.Outlined.Extension,
                        contentDescription = null,
                        modifier = Modifier.size(NexaIconSize.xs)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isInstalled) "Update Konfigurasi" else "Pasang MCP",
                        maxLines = 1
                    )
                }

                if (isInstalled) {
                    OutlinedButton(
                        onClick = { onUseMcpInChat(template.samplePrompt) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .testTag("use_mcp_chat_${template.slug}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = null,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Pakai di Chat", maxLines = 1)
                    }
                } else if (template.envKeyName != null) {
                    OutlinedButton(
                        onClick = { onConfigureTemplate(template) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(4.dp))
                        Text("Token")
                    }
                }
            }
        }
    }

    // Custom / Additional MCP Servers list
    val customMcpTools = mcpTools.filter { it.slug !in BuiltInMcpTemplates.map { t -> t.slug }.toSet() }
    if (customMcpTools.isNotEmpty()) {
        item {
            SectionHeader(title = "Custom MCP Servers Terdaftar")
        }
        items(customMcpTools, key = { it.id }) { tool ->
            BentoTile(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tool.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${tool.binaryCommand} ${tool.defaultArgs}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Switch(
                        checked = tool.enabled,
                        onCheckedChange = { onToggleToolEnabled(tool.id, it) }
                    )
                    IconButton(onClick = { onDeleteTool(tool) }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete MCP")
                    }
                }
            }
        }
    }
}

@Composable
fun ConfigureMcpTemplateDialog(
    template: McpServerTemplate,
    workspaceName: String,
    onDismiss: () -> Unit,
    onConfirm: (apiToken: String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var apiToken by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Setup ${template.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Text(
                    text = "MCP ini akan dipasang ke direktori project '$workspaceName' (otomatis membuat file `mcp.json` dan mendaftarkannya ke Agent Chat).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (template.envKeyName != null) {
                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = { Text(template.envKeyName) },
                        placeholder = { Text(template.envKeyHint) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mcp_token_input")
                    )
                }
                TerminalOutputBlock(
                    title = "Command MCP (${template.slug})",
                    stdout = "${template.command} ${template.args}"
                )
                if (template.installCommand.isNotBlank()) {
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(template.installCommand)) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Perintah Install Termux")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(apiToken.trim()) },
                modifier = Modifier.testTag("confirm_install_mcp_button")
            ) {
                Text("Simpan & Aktifkan MCP")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
fun AddCustomMcpDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, binary: String, args: String, envVar: String, description: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var binary by remember { mutableStateOf("npx") }
    var args by remember { mutableStateOf("-y @modelcontextprotocol/server-everything") }
    var envVar by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Custom MCP Server") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama MCP (contoh: Notion MCP, Figma MCP)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = binary,
                    onValueChange = { binary = it },
                    label = { Text("Command (npx / uvx / node / python)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = args,
                    onValueChange = { args = it },
                    label = { Text("Arguments") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = envVar,
                    onValueChange = { envVar = it },
                    label = { Text("Env Var Opsional (KEY=VALUE)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Deskripsi Singkat") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && binary.isNotBlank()) {
                        onConfirm(name.trim(), binary.trim(), args.trim(), envVar.trim(), description.trim())
                    }
                }
            ) {
                Text("Simpan MCP")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
