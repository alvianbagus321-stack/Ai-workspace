package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.ExternalToolEntity
import com.example.ui.components.BentoTile
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusChip
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

data class McpServerTemplate(
    val slug: String,
    val name: String,
    val badge: String,
    val transportType: String = "REMOTE_OAUTH", // REMOTE_OAUTH, REMOTE_HTTP, MCP_TUNNEL, STDIO
    val endpointUrl: String = "",
    val oauthAuthorizeUrl: String? = null,
    val oauthTokenUrl: String? = null,
    val oauthRegistrationUrl: String? = null,
    val oauthScopes: String = "",
    val command: String = "",
    val args: String = "",
    val installCommand: String = "",
    val envKeyName: String? = null,
    val envKeyHint: String = "",
    val description: String,
    val samplePrompt: String
)

val BuiltInMcpTemplates: List<McpServerTemplate> = listOf(
    McpServerTemplate(
        slug = "canva-mcp",
        name = "Canva Design MCP (OAuth Login)",
        badge = "OAuth 2.1 · Design",
        transportType = "REMOTE_OAUTH",
        endpointUrl = "https://mcp.canva.com/mcp",
        oauthScopes = "design:content:read design:content:write design:meta:read asset:read asset:write brandtemplate:meta:read brandtemplate:content:read profile:read",
        envKeyName = "CANVA_ACCESS_TOKEN",
        envKeyHint = "Opsional: Kosongkan untuk Login OAuth browser langsung, atau isi Access Token / Client ID",
        description = "Login akun Canva via OAuth 2.1 (PKCE) untuk membuat & mengedit desain Canva, slide presentasi, poster, dan ekspor aset langsung dari chat agent.",
        samplePrompt = "Gunakan MCP Canva (canva-mcp) melalui mcp.list_tools dan mcp.call_tool untuk melihat desain Canva saya dan menyiapkan konsep desain baru."
    ),
    McpServerTemplate(
        slug = "github-mcp",
        name = "GitHub Copilot & Repo MCP",
        badge = "OAuth / PAT · Git & PRs",
        transportType = "REMOTE_OAUTH",
        endpointUrl = "https://api.githubcopilot.com/mcp/",
        oauthAuthorizeUrl = "https://github.com/login/oauth/authorize",
        oauthTokenUrl = "https://github.com/login/oauth/access_token",
        oauthScopes = "repo read:org workflow user",
        envKeyName = "GITHUB_PERSONAL_ACCESS_TOKEN",
        envKeyHint = "Login OAuth GitHub atau tempel Personal Access Token (ghp_... / github_pat_...)",
        description = "Remote GitHub MCP resmi untuk mengelola repository, Pull Request, Issue, Actions, dan pencarian kode lewat OAuth atau PAT.",
        samplePrompt = "Gunakan MCP GitHub (github-mcp) melalui mcp.list_tools dan mcp.call_tool untuk memeriksa daftar repository, branch, dan issue terbaru."
    ),
    McpServerTemplate(
        slug = "notion-mcp",
        name = "Notion Workspace MCP (OAuth)",
        badge = "OAuth 2.1 · Docs & Wiki",
        transportType = "REMOTE_OAUTH",
        endpointUrl = "https://mcp.notion.com/mcp",
        oauthScopes = "",
        envKeyName = "NOTION_TOKEN",
        envKeyHint = "Opsional: Kosongkan untuk Login OAuth Notion, atau isi Internal Integration Token (ntn_...)",
        description = "Hubungkan Notion dengan 1-Tap OAuth Login untuk membaca/menulis halaman, database, catatan arsitektur, dan spesifikasi produk.",
        samplePrompt = "Gunakan MCP Notion (notion-mcp) untuk mencari halaman dokumentasi proyek dan merangkum isinya."
    ),
    McpServerTemplate(
        slug = "figma-mcp",
        name = "Figma Dev Mode MCP (OAuth)",
        badge = "OAuth 2.1 · UI/UX",
        transportType = "REMOTE_OAUTH",
        endpointUrl = "https://mcp.figma.com/mcp",
        oauthScopes = "",
        envKeyName = "FIGMA_ACCESS_TOKEN",
        envKeyHint = "Opsional: Kosongkan untuk Login OAuth Figma, atau isi Personal Access Token Figma (figd_...)",
        description = "Inspeksi frame Figma, design tokens, komponen UI, dan konversi desain ke kode secara akurat menggunakan Remote Figma MCP.",
        samplePrompt = "Gunakan MCP Figma (figma-mcp) untuk memeriksa daftar tool desain dan komponen UI yang tersedia."
    ),
    McpServerTemplate(
        slug = "linear-mcp",
        name = "Linear Issue & Project MCP (OAuth)",
        badge = "OAuth 2.1 · Issue Tracker",
        transportType = "REMOTE_OAUTH",
        endpointUrl = "https://mcp.linear.app/mcp",
        oauthScopes = "read write",
        envKeyName = "LINEAR_API_KEY",
        envKeyHint = "Opsional: Kosongkan untuk Login OAuth Linear, atau isi Linear API Key (lin_api_...)",
        description = "Kelola issue Linear, sprint cycle, roadmap produk, dan update status tiket langsung melalui OAuth.",
        samplePrompt = "Gunakan MCP Linear (linear-mcp) untuk mengambil daftar issue aktif dan prioritas sprint saat ini."
    ),
    McpServerTemplate(
        slug = "supabase-mcp",
        name = "Supabase Cloud MCP (OAuth)",
        badge = "OAuth 2.1 · Postgres & Edge",
        transportType = "REMOTE_OAUTH",
        endpointUrl = "https://mcp.supabase.com/mcp",
        oauthScopes = "",
        envKeyName = "SUPABASE_ACCESS_TOKEN",
        envKeyHint = "Opsional: Kosongkan untuk Login OAuth Supabase, atau isi Personal Access Token (sbp_...)",
        description = "Kelola project Supabase, inspeksi skema tabel Postgres, jalankan migrasi SQL, dan cek Edge Functions lewat OAuth.",
        samplePrompt = "Gunakan MCP Supabase (supabase-mcp) untuk memeriksa daftar project dan skema database."
    ),
    McpServerTemplate(
        slug = "sentry-mcp",
        name = "Sentry Error & Trace MCP (OAuth)",
        badge = "OAuth 2.1 · Crash & Logs",
        transportType = "REMOTE_OAUTH",
        endpointUrl = "https://mcp.sentry.dev/mcp",
        oauthScopes = "",
        envKeyName = "SENTRY_AUTH_TOKEN",
        envKeyHint = "Opsional: Kosongkan untuk Login OAuth Sentry, atau isi Auth Token Sentry",
        description = "Analisis stacktrace crash, issue produksi, dan performa aplikasi langsung dari Sentry melalui OAuth.",
        samplePrompt = "Gunakan MCP Sentry (sentry-mcp) untuk menganalisis error terbaru dan menyarankan perbaikan."
    ),
    McpServerTemplate(
        slug = "local-endpoint-mcp",
        name = "Local Endpoint MCP (Termux / Debian Loopback)",
        badge = "Local Endpoint · 127.0.0.1",
        transportType = "LOCAL_ENDPOINT",
        endpointUrl = "http://127.0.0.1:3000/mcp",
        envKeyName = "LOCAL_MCP_BEARER_TOKEN",
        envKeyHint = "Opsional: Bearer token jika server MCP lokal menggunakan autentikasi",
        description = "Hubungkan server MCP HTTP/SSE yang berjalan secara lokal di Termux atau proot-distro Debian (misal `http://127.0.0.1:3000/mcp`, `:8080/mcp`, `:8000/sse`, atau `http://localhost:<port>/mcp`).",
        samplePrompt = "Gunakan Local Endpoint MCP (local-endpoint-mcp) dengan mcp.list_tools dan mcp.call_tool untuk memuat daftar tool dari server MCP lokal."
    ),
    McpServerTemplate(
        slug = "cloudflare-tunnel-mcp",
        name = "MCP Tunnel / Remote HTTPS Gateway",
        badge = "MCP Tunnel · HTTPS",
        transportType = "MCP_TUNNEL",
        endpointUrl = "http://127.0.0.1:8080/mcp",
        envKeyName = "MCP_TUNNEL_BEARER_TOKEN",
        envKeyHint = "Opsional: Bearer token untuk autentikasi MCP Tunnel (Cloudflare / ngrok / Tailscale / Loopback)",
        description = "Hubungkan server MCP lokal atau remote melalui MCP Tunnel (Cloudflare TryCloudflare, ngrok, Tailscale Funnel, atau loopback port).",
        samplePrompt = "Gunakan MCP Tunnel (cloudflare-tunnel-mcp) dengan mcp.list_tools untuk memuat daftar tool dari endpoint tunnel."
    )
)

@Composable
fun WorkspaceMcpTab(
    workspaceName: String,
    workspaceRootPath: String,
    externalTools: List<ExternalToolEntity>,
    probingMcpSlug: String? = null,
    onInstallMcpTemplate: (template: McpServerTemplate, apiToken: String) -> Unit,
    onStartMcpOAuthLogin: (
        template: McpServerTemplate?,
        existingTool: ExternalToolEntity?,
        endpointUrl: String,
        clientId: String,
        clientSecret: String,
        bearerToken: String
    ) -> Unit = { tpl, _, _, _, _, token ->
        if (tpl != null) onInstallMcpTemplate(tpl, token)
    },
    onProbeMcpServer: (ExternalToolEntity) -> Unit = {},
    onDisconnectMcpServer: (ExternalToolEntity) -> Unit = {},
    onAddCustomMcp: (name: String, binary: String, args: String, envVar: String, description: String) -> Unit,
    onAddCustomRemoteMcp: (
        name: String,
        transportType: String,
        endpointUrl: String,
        bearerToken: String,
        clientId: String,
        customHeaders: String,
        description: String,
        startOAuthImmediately: Boolean
    ) -> Unit = { name, _, endpointUrl, bearerToken, _, _, desc, _ ->
        onAddCustomMcp(name, "https", endpointUrl, bearerToken, desc)
    },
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
            probingMcpSlug = probingMcpSlug,
            onQuickOAuthLoginTemplate = { template ->
                val existing = externalTools.firstOrNull { it.slug == template.slug }
                if (template.transportType == "MCP_TUNNEL" || template.transportType == "LOCAL_ENDPOINT") {
                    configuringTemplate = template
                } else {
                    onStartMcpOAuthLogin(
                        template,
                        existing,
                        existing?.endpointUrl?.ifBlank { template.endpointUrl } ?: template.endpointUrl,
                        "",
                        "",
                        ""
                    )
                }
            },
            onConfigureTemplate = { configuringTemplate = it },
            onProbeMcpServer = onProbeMcpServer,
            onDisconnectMcpServer = onDisconnectMcpServer,
            onOpenCustomMcpDialog = { showCustomMcpDialog = true },
            onToggleToolEnabled = onToggleToolEnabled,
            onDeleteTool = onDeleteTool,
            onUseMcpInChat = onUseMcpInChat
        )
    }

    configuringTemplate?.let { template ->
        val existing = externalTools.firstOrNull { it.slug == template.slug }
        ConfigureMcpTemplateDialog(
            template = template,
            existingTool = existing,
            workspaceName = workspaceName,
            onDismiss = { configuringTemplate = null },
            onStartOAuthLogin = { endpointUrl, clientId, clientSecret ->
                onStartMcpOAuthLogin(template, existing, endpointUrl, clientId, clientSecret, "")
                configuringTemplate = null
            },
            onSaveTokenOrEndpoint = { endpointUrl, bearerToken ->
                onStartMcpOAuthLogin(template, existing, endpointUrl, "", "", bearerToken)
                configuringTemplate = null
            }
        )
    }

    if (showCustomMcpDialog) {
        AddCustomMcpDialog(
            onDismiss = { showCustomMcpDialog = false },
            onConfirmRemote = { name, transportType, endpointUrl, bearerToken, clientId, headers, desc, startOAuth ->
                onAddCustomRemoteMcp(name, transportType, endpointUrl, bearerToken, clientId, headers, desc, startOAuth)
                showCustomMcpDialog = false
            },
            onConfirmStdio = { name, binary, args, envVar, desc ->
                onAddCustomMcp(name, binary, args, envVar, desc)
                showCustomMcpDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.mcpSetupLazyItems(
    workspaceName: String,
    workspaceRootPath: String,
    externalTools: List<ExternalToolEntity>,
    probingMcpSlug: String? = null,
    onQuickOAuthLoginTemplate: (McpServerTemplate) -> Unit,
    onConfigureTemplate: (McpServerTemplate) -> Unit,
    onProbeMcpServer: (ExternalToolEntity) -> Unit = {},
    onDisconnectMcpServer: (ExternalToolEntity) -> Unit = {},
    onOpenCustomMcpDialog: () -> Unit,
    onToggleToolEnabled: (String, Boolean) -> Unit,
    onDeleteTool: (ExternalToolEntity) -> Unit,
    onUseMcpInChat: (String) -> Unit
) {
    val mcpTools = externalTools.filter {
        it.category.contains("MCP", ignoreCase = true) || it.slug.endsWith("-mcp")
    }

    item {
        BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LOCAL ENDPOINT · MCP OAUTH 2.1 · MCP TUNNEL · HTTPS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Local Endpoint, Canva, GitHub, Notion & Tunnel",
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
                text = "Tambahkan Local Endpoint MCP (`http://127.0.0.1:<port>/mcp` atau `http://localhost:<port>/sse` di Termux/Debian), Login OAuth 2.1 (Canva, GitHub, Notion, Figma, Linear, Supabase, Sentry), MCP Tunnel, atau HTTPS Endpoint.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(NexaSpacing.sm))
            Button(
                onClick = onOpenCustomMcpDialog,
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("add_custom_mcp_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(6.dp))
                Text("Tambah Custom MCP (Local Endpoint / Tunnel / HTTPS / CLI)")
            }
        }
    }

    item {
        SectionHeader(
            title = "Official OAuth & Tunnel MCP Servers",
            subtitle = "Ketuk 'Login OAuth' untuk masuk lewat browser, atau 'Cabut / Hapus' untuk memutus akses"
        )
    }

    items(BuiltInMcpTemplates, key = { "tpl_${it.slug}" }) { template ->
        val nexaColors = LocalNexaColors.current
        val existingTool = mcpTools.firstOrNull { it.slug == template.slug }
        val isInstalled = existingTool != null
        val isEnabled = existingTool?.enabled == true
        val oauthStatus = existingTool?.oauthStatus ?: "NONE"
        val isConnected = isEnabled && (oauthStatus == "CONNECTED" || existingTool?.installedInTermux == true)
        val isProbing = probingMcpSlug == template.slug
        val discoveredList = existingTool?.discoveredToolsCsv
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        BentoTile(
            highlighted = isConnected || isEnabled,
            accentBorder = when {
                isConnected -> nexaColors.success
                oauthStatus == "PENDING" -> nexaColors.warning
                oauthStatus == "ERROR" || oauthStatus == "EXPIRED" -> nexaColors.danger
                else -> null
            },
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusChip(
                            label = when {
                                isConnected -> "OAuth Terhubung"
                                oauthStatus == "PENDING" -> "Menunggu Login Browser..."
                                oauthStatus == "EXPIRED" -> "Token Kedaluwarsa"
                                oauthStatus == "ERROR" -> "Perlu Login Ulang"
                                isEnabled -> "Aktif di Project"
                                else -> template.badge
                            },
                            color = when {
                                isConnected -> nexaColors.success
                                oauthStatus == "PENDING" -> nexaColors.warning
                                oauthStatus == "EXPIRED" || oauthStatus == "ERROR" -> nexaColors.danger
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                        existingTool?.oauthAccountLabel?.takeIf { it.isNotBlank() }?.let { acct ->
                            StatusChip(
                                label = acct,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (discoveredList.isNotEmpty()) {
                            StatusChip(
                                label = "${discoveredList.size} Tools Ready",
                                color = nexaColors.success
                            )
                        }
                    }
                    Text(
                        text = template.name,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = existingTool?.endpointUrl?.ifBlank { template.endpointUrl } ?: template.endpointUrl,
                        style = MonoCodeStyle,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = template.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (discoveredList.isNotEmpty()) {
                        Text(
                            text = "Tools: ${discoveredList.take(8).joinToString(", ")}${if (discoveredList.size > 8) " +${discoveredList.size - 8} lagi" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = nexaColors.success,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (existingTool != null) {
                    Switch(
                        checked = existingTool.enabled,
                        onCheckedChange = { onToggleToolEnabled(existingTool.id, it) }
                    )
                }
            }

            Spacer(Modifier.height(NexaSpacing.sm))

            // Primary Action Row: Login OAuth / Setup + Token/Config OR Pakai di Chat
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Button(
                    onClick = { onQuickOAuthLoginTemplate(template) },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("install_mcp_${template.slug}")
                ) {
                    Icon(
                        imageVector = when {
                            isConnected -> Icons.Outlined.Check
                            template.transportType == "LOCAL_ENDPOINT" || template.transportType == "MCP_TUNNEL" -> Icons.Outlined.CloudSync
                            else -> Icons.AutoMirrored.Outlined.Login
                        },
                        contentDescription = null,
                        modifier = Modifier.size(NexaIconSize.xs)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            isConnected && template.transportType == "LOCAL_ENDPOINT" -> "Atur Local Endpoint"
                            isConnected -> "Login Ulang OAuth"
                            template.transportType == "LOCAL_ENDPOINT" -> "Atur Local Endpoint"
                            template.transportType == "MCP_TUNNEL" -> "Atur Tunnel"
                            else -> "Login OAuth"
                        },
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = { onConfigureTemplate(template) },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("config_mcp_${template.slug}")
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = "Konfigurasi Token & Endpoint", modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(4.dp))
                    Text("Token / URL", maxLines = 1)
                }
            }

            // Secondary Action Row when Installed: Test/Probe Tools, Use in Chat, Revoke/Disconnect, Delete
            if (existingTool != null) {
                Spacer(Modifier.height(NexaSpacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    OutlinedButton(
                        onClick = { onProbeMcpServer(existingTool) },
                        enabled = !isProbing,
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("probe_mcp_${template.slug}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Muat daftar tool MCP",
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isProbing) "Memuat..." else "Muat Tool", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { onUseMcpInChat(template.samplePrompt) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("use_mcp_chat_${template.slug}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = null,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Pakai di Chat", maxLines = 1)
                    }
                }

                Spacer(Modifier.height(NexaSpacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    OutlinedButton(
                        onClick = { onDisconnectMcpServer(existingTool) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("revoke_mcp_${template.slug}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LinkOff,
                            contentDescription = "Cabut OAuth ${template.name}",
                            tint = nexaColors.warning,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Cabut OAuth", color = nexaColors.warning, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { onDeleteTool(existingTool) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("delete_mcp_${template.slug}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Hapus MCP ${template.name}",
                            tint = nexaColors.danger,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Hapus MCP", color = nexaColors.danger, maxLines = 1)
                    }
                }
            }
        }
    }

    // Custom / Additional MCP Servers (Tunnel, HTTPS Endpoint, or STDIO CLI)
    val builtInSlugs = BuiltInMcpTemplates.map { it.slug }.toSet()
    val customMcpTools = mcpTools.filter { it.slug !in builtInSlugs }
    if (customMcpTools.isNotEmpty()) {
        item {
            SectionHeader(
                title = "Custom MCP Servers (Tunnel · HTTPS · CLI)",
                subtitle = "Kelola, tes koneksi, cabut token, atau hapus custom MCP server"
            )
        }
        items(customMcpTools, key = { it.id }) { tool ->
            val nexaColors = LocalNexaColors.current
            val isRemote = tool.transportType != "STDIO" || !tool.endpointUrl.isNullOrBlank()
            val isProbing = probingMcpSlug == tool.slug
            val discoveredList = tool.discoveredToolsCsv
                .split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }

            BentoTile(
                highlighted = tool.enabled,
                accentBorder = if (tool.oauthStatus == "CONNECTED") nexaColors.success else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_mcp_card_${tool.slug}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            StatusChip(
                                label = when (tool.transportType) {
                                    "LOCAL_ENDPOINT" -> "Local Endpoint"
                                    "MCP_TUNNEL" -> "MCP Tunnel"
                                    "REMOTE_OAUTH" -> "Remote OAuth"
                                    "REMOTE_HTTP" -> "HTTPS Endpoint"
                                    else -> "Local CLI (STDIO)"
                                },
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (tool.oauthStatus == "CONNECTED") {
                                StatusChip(label = "Terhubung", color = nexaColors.success)
                            }
                            if (discoveredList.isNotEmpty()) {
                                StatusChip(label = "${discoveredList.size} Tools", color = nexaColors.success)
                            }
                        }
                        Text(tool.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isRemote) tool.endpointUrl.orEmpty().ifBlank { tool.defaultArgs } else "${tool.binaryCommand} ${tool.defaultArgs}",
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val descText = tool.description.orEmpty()
                        if (descText.isNotBlank()) {
                            Text(
                                text = descText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (discoveredList.isNotEmpty()) {
                            Text(
                                text = "Tools: ${discoveredList.take(8).joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = nexaColors.success,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = tool.enabled,
                        onCheckedChange = { onToggleToolEnabled(tool.id, it) }
                    )
                }

                Spacer(Modifier.height(NexaSpacing.sm))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    if (isRemote) {
                        OutlinedButton(
                            onClick = { onProbeMcpServer(tool) },
                            enabled = !isProbing,
                            shape = RoundedCornerShape(NexaRadius.pill),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                .testTag("probe_custom_mcp_${tool.slug}")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Tes & Muat Tool", modifier = Modifier.size(NexaIconSize.xs))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isProbing) "Memuat..." else "Tes & Muat Tool", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onUseMcpInChat("Gunakan MCP ${tool.name} (${tool.slug}) dengan mcp.list_tools dan mcp.call_tool untuk membantu tugas di project ini.")
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("use_custom_mcp_${tool.slug}")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(4.dp))
                        Text("Pakai di Chat", maxLines = 1)
                    }
                }

                Spacer(Modifier.height(NexaSpacing.xs))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    if (isRemote) {
                        OutlinedButton(
                            onClick = { onDisconnectMcpServer(tool) },
                            shape = RoundedCornerShape(NexaRadius.pill),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                .testTag("revoke_custom_mcp_${tool.slug}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LinkOff,
                                contentDescription = "Cabut akses ${tool.name}",
                                tint = nexaColors.warning,
                                modifier = Modifier.size(NexaIconSize.xs)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Cabut Akses", color = nexaColors.warning, maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = { onDeleteTool(tool) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("delete_custom_mcp_${tool.slug}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Hapus MCP ${tool.name}",
                            tint = nexaColors.danger,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Hapus MCP", color = nexaColors.danger, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun ConfigureMcpTemplateDialog(
    template: McpServerTemplate,
    existingTool: ExternalToolEntity? = null,
    workspaceName: String,
    onDismiss: () -> Unit,
    onStartOAuthLogin: (endpointUrl: String, clientId: String, clientSecret: String) -> Unit,
    onSaveTokenOrEndpoint: (endpointUrl: String, bearerToken: String) -> Unit
) {
    var endpointUrl by remember(template, existingTool) {
        mutableStateOf(existingTool?.endpointUrl?.ifBlank { template.endpointUrl } ?: template.endpointUrl)
    }
    var clientId by remember { mutableStateOf("") }
    var clientSecret by remember { mutableStateOf("") }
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
                    text = "Hubungkan '${template.name}' ke project '$workspaceName'. Kamu bisa langsung Login OAuth 2.1 lewat browser (otomatis menggunakan PKCE & Dynamic Client Registration) atau memasukkan Bearer Token / PAT secara manual.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = endpointUrl,
                    onValueChange = { endpointUrl = it },
                    label = { Text("MCP HTTPS / Tunnel Endpoint URL") },
                    singleLine = true,
                    textStyle = MonoCodeStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_endpoint_url_input")
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("OAuth Client ID (Opsional - kosongkan untuk Auto Dynamic Registration)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_oauth_client_id_input")
                )
                if (clientId.isNotBlank()) {
                    OutlinedTextField(
                        value = clientSecret,
                        onValueChange = { clientSecret = it },
                        label = { Text("OAuth Client Secret (Opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (template.envKeyName != null) {
                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = { Text("Atau Bearer Token / PAT (${template.envKeyName})") },
                        placeholder = { Text(template.envKeyHint) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mcp_token_input")
                    )
                }
                TerminalOutputBlock(
                    title = "Callback Redirect URI (OAuth 2.1 PKCE)",
                    stdout = "nexa://oauth/callback\nEndpoint: $endpointUrl"
                )
            }
        },
        confirmButton = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End
            ) {
                Button(
                    onClick = {
                        if (apiToken.isNotBlank()) {
                            onSaveTokenOrEndpoint(endpointUrl.trim(), apiToken.trim())
                        } else {
                            onStartOAuthLogin(endpointUrl.trim(), clientId.trim(), clientSecret.trim())
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("confirm_install_mcp_button")
                ) {
                    Icon(
                        imageVector = if (apiToken.isNotBlank()) Icons.Outlined.Key else Icons.AutoMirrored.Outlined.Login,
                        contentDescription = null,
                        modifier = Modifier.size(NexaIconSize.xs)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (apiToken.isNotBlank()) "Simpan Token & Hubungkan MCP"
                        else "Login OAuth via Browser"
                    )
                }
                if ((template.transportType == "MCP_TUNNEL" || template.transportType == "LOCAL_ENDPOINT") && apiToken.isBlank()) {
                    OutlinedButton(
                        onClick = { onSaveTokenOrEndpoint(endpointUrl.trim(), "") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Text(
                            if (template.transportType == "LOCAL_ENDPOINT") "Simpan Local Endpoint Tanpa Token"
                            else "Simpan URL Tunnel Tanpa Token"
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCustomMcpDialog(
    onDismiss: () -> Unit,
    onConfirmRemote: (
        name: String,
        transportType: String,
        endpointUrl: String,
        bearerToken: String,
        clientId: String,
        customHeaders: String,
        description: String,
        startOAuthImmediately: Boolean
    ) -> Unit,
    onConfirmStdio: (name: String, binary: String, args: String, envVar: String, description: String) -> Unit
) {
    // 0 = Local Endpoint, 1 = MCP Tunnel, 2 = HTTPS / OAuth, 3 = Local CLI (STDIO)
    var selectedModeIndex by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var endpointUrl by remember { mutableStateOf("http://127.0.0.1:3000/mcp") }
    var localHost by remember { mutableStateOf("127.0.0.1") }
    var localPort by remember { mutableStateOf("3000") }
    var localPath by remember { mutableStateOf("/mcp") }
    var bearerToken by remember { mutableStateOf("") }
    var oauthClientId by remember { mutableStateOf("") }
    var customHeaders by remember { mutableStateOf("") }
    var binary by remember { mutableStateOf("npx") }
    var args by remember { mutableStateOf("-y @modelcontextprotocol/server-everything") }
    var envVar by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    fun syncLocalEndpointUrl() {
        val cleanHost = localHost.trim().ifBlank { "127.0.0.1" }
        val cleanPort = localPort.trim().filter { it.isDigit() }.ifBlank { "3000" }
        val cleanPath = localPath.trim().let {
            if (it.isBlank()) "/mcp" else if (it.startsWith("/")) it else "/$it"
        }
        endpointUrl = "http://$cleanHost:$cleanPort$cleanPath"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Custom MCP Server") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                SegmentedCapsuleBar(
                    labels = listOf("Local Endpoint", "Tunnel", "HTTPS/OAuth", "CLI"),
                    selectedIndex = selectedModeIndex,
                    onSelect = { idx ->
                        selectedModeIndex = idx
                        when (idx) {
                            0 -> {
                                syncLocalEndpointUrl()
                            }
                            1 -> if (endpointUrl.startsWith("http://127.0.0.1") || endpointUrl.startsWith("http://localhost") || endpointUrl == "https://") {
                                endpointUrl = "https://your-tunnel.trycloudflare.com/mcp"
                            }
                            2 -> if (endpointUrl.startsWith("http://") || endpointUrl.contains("trycloudflare")) {
                                endpointUrl = "https://mcp.canva.com/mcp"
                            }
                        }
                    },
                    tagPrefix = "custom_mcp_mode"
                )

                Spacer(Modifier.height(4.dp))

                when (selectedModeIndex) {
                    0 -> {
                        Text(
                            text = "Hubungkan Local Endpoint MCP (Streamable HTTP / SSE JSON-RPC) yang berjalan di perangkat ini, di dalam Termux, atau proot-distro Debian (`http://127.0.0.1:<port>/mcp` atau `http://localhost:<port>/sse`).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Preset Local Endpoint Cepat:",
                            style = MaterialTheme.typography.labelMedium
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                Triple("Local :3000/mcp", "3000", "/mcp"),
                                Triple("Local :8080/mcp", "8080", "/mcp"),
                                Triple("Local :8000/sse", "8000", "/sse"),
                                Triple("Local :5173/mcp", "5173", "/mcp"),
                                Triple("Local :4000/mcp", "4000", "/mcp")
                            ).forEach { (label, presetPort, presetPath) ->
                                val sampleUrl = "http://$localHost:$presetPort$presetPath"
                                FilterChip(
                                    selected = endpointUrl == sampleUrl,
                                    onClick = {
                                        localPort = presetPort
                                        localPath = presetPath
                                        syncLocalEndpointUrl()
                                        if (name.isBlank()) name = "Local MCP ($presetPort)"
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
                                value = localHost,
                                onValueChange = {
                                    localHost = it
                                    syncLocalEndpointUrl()
                                },
                                label = { Text("Host Lokal") },
                                singleLine = true,
                                textStyle = MonoCodeStyle,
                                modifier = Modifier
                                    .weight(0.42f)
                                    .testTag("local_mcp_host_input")
                            )
                            OutlinedTextField(
                                value = localPort,
                                onValueChange = {
                                    localPort = it
                                    syncLocalEndpointUrl()
                                },
                                label = { Text("Port") },
                                singleLine = true,
                                textStyle = MonoCodeStyle,
                                modifier = Modifier
                                    .weight(0.28f)
                                    .testTag("local_mcp_port_input")
                            )
                            OutlinedTextField(
                                value = localPath,
                                onValueChange = {
                                    localPath = it
                                    syncLocalEndpointUrl()
                                },
                                label = { Text("Path") },
                                singleLine = true,
                                textStyle = MonoCodeStyle,
                                modifier = Modifier
                                    .weight(0.30f)
                                    .testTag("local_mcp_path_input")
                            )
                        }
                    }

                    1 -> {
                        Text(
                            text = "Gunakan MCP Tunnel untuk menyambungkan server MCP dari laptop/cloud/Termux lewat Cloudflare Tunnel (`trycloudflare.com`), ngrok, Tailscale Funnel, atau loopback (`http://127.0.0.1:8080/mcp`).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "Cloudflare Tunnel" to "https://my-mcp.trycloudflare.com/mcp",
                                "ngrok Tunnel" to "https://my-mcp.ngrok-free.app/mcp",
                                "Tailscale Funnel" to "https://machine.tailnet.ts.net/mcp",
                                "Loopback :8080" to "http://127.0.0.1:8080/mcp"
                            ).forEach { (label, sampleUrl) ->
                                FilterChip(
                                    selected = endpointUrl == sampleUrl,
                                    onClick = {
                                        endpointUrl = sampleUrl
                                        if (name.isBlank()) name = label
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    2 -> {
                        Text(
                            text = "Hubungkan Remote MCP Server melalui HTTPS Streamable HTTP / SSE JSON-RPC dengan dukungan OAuth 2.1 Login atau Bearer Token.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    else -> {
                        Text(
                            text = "Jalankan binary MCP berbasis STDIO lokal di dalam Termux / Debian proot (`npx`, `uvx`, `node`, `python`).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = {
                        Text(
                            when (selectedModeIndex) {
                                0 -> "Nama Local MCP (contoh: Local Postgres MCP, Termux MCP)"
                                else -> "Nama MCP Server (contoh: Canva MCP, My Tunnel MCP)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_mcp_name_input")
                )

                if (selectedModeIndex in 0..2) {
                    OutlinedTextField(
                        value = endpointUrl,
                        onValueChange = { endpointUrl = it },
                        label = {
                            Text(
                                when (selectedModeIndex) {
                                    0 -> "Local MCP Endpoint URL (http://127.0.0.1:3000/mcp)"
                                    1 -> "URL MCP Tunnel (https://... atau http://127.0.0.1:...)"
                                    else -> "HTTPS MCP Endpoint URL (https://.../mcp)"
                                }
                            )
                        },
                        singleLine = true,
                        textStyle = MonoCodeStyle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_mcp_url_input")
                    )
                    OutlinedTextField(
                        value = bearerToken,
                        onValueChange = { bearerToken = it },
                        label = { Text("Bearer Token / API Key Opsional (Disimpan di Keystore)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_mcp_token_input")
                    )
                    if (selectedModeIndex == 2) {
                        OutlinedTextField(
                            value = oauthClientId,
                            onValueChange = { oauthClientId = it },
                            label = { Text("OAuth Client ID Opsional (kosongkan untuk Auto Dynamic Reg)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = customHeaders,
                        onValueChange = { customHeaders = it },
                        label = { Text("Custom Header Opsional (KEY=VALUE)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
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
                }

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Deskripsi Singkat") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End
            ) {
                Button(
                    onClick = {
                        if (selectedModeIndex == 3) {
                            if (name.isNotBlank() && binary.isNotBlank()) {
                                onConfirmStdio(name.trim(), binary.trim(), args.trim(), envVar.trim(), description.trim())
                            }
                        } else {
                            val resolvedName = name.trim().ifBlank {
                                if (selectedModeIndex == 0) "Local MCP ($localPort)" else ""
                            }
                            if (resolvedName.isNotBlank() && endpointUrl.isNotBlank()) {
                                val transport = when (selectedModeIndex) {
                                    0 -> "LOCAL_ENDPOINT"
                                    1 -> "MCP_TUNNEL"
                                    else -> "REMOTE_HTTP"
                                }
                                onConfirmRemote(
                                    resolvedName,
                                    transport,
                                    endpointUrl.trim(),
                                    bearerToken.trim(),
                                    oauthClientId.trim(),
                                    customHeaders.trim(),
                                    description.trim(),
                                    false
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("save_custom_mcp_button")
                ) {
                    Text(
                        if (selectedModeIndex == 0) "Simpan & Hubungkan Local Endpoint MCP"
                        else "Simpan & Hubungkan MCP"
                    )
                }

                if (selectedModeIndex == 1 || selectedModeIndex == 2) {
                    OutlinedButton(
                        onClick = {
                            if (name.isNotBlank() && endpointUrl.isNotBlank()) {
                                onConfirmRemote(
                                    name.trim(),
                                    "REMOTE_OAUTH",
                                    endpointUrl.trim(),
                                    bearerToken.trim(),
                                    oauthClientId.trim(),
                                    customHeaders.trim(),
                                    description.trim(),
                                    true
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("save_and_oauth_custom_mcp_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Login, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan & Login OAuth via Browser")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}
