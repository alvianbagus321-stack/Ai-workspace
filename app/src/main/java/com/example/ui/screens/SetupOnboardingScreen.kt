package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.AgentPermissionPreset
import com.example.core.model.DeviceAccessMode
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.preferences.NexaSettings
import com.example.device.AccessibilityRuntimeState
import com.example.device.DevicePermissionSnapshot
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxEnvironmentDetector
import com.example.execution.termux.TermuxEnvironmentStatus
import com.example.ui.components.BentoTile
import com.example.ui.components.DeviceAccessModeGrid
import com.example.ui.components.ObsidianAtmosphereBackground
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.LocalNexaUiConfig
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

private const val TOTAL_SETUP_STEPS = 6

@Composable
fun SetupOnboardingScreen(
    settings: NexaSettings,
    termuxStatus: TermuxEnvironmentStatus,
    bridgeHealth: BridgeHealthResponse,
    permissionSnapshot: DevicePermissionSnapshot,
    accessibilityState: AccessibilityRuntimeState,
    onStorageTreeGranted: (Uri) -> Unit,
    onRefreshPermissions: () -> Unit,
    onToggleAccessibilityPaused: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefreshBridge: () -> Unit,
    onLaunchTermux: () -> Unit,
    onStartSavedBridgeViaRunCommand: () -> Unit,
    onOneClickSetupLoopback: ((String) -> Unit) -> Unit = {},
    onGetBridgeOnePasteInstaller: () -> String,
    onSetLinuxEnvironmentMode: (LinuxEnvironmentMode) -> Unit,
    onGetLinuxDistroSetupGuide: () -> String,
    onGetAntigravityGuide: () -> String,
    onGetOpenCodeGuide: () -> String,
    onSetDeviceAccessMode: (DeviceAccessMode) -> Unit,
    onSetAgentPermissionPreset: (AgentPermissionPreset) -> Unit,
    onCompleteSetup: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val uiConfig = LocalNexaUiConfig.current
    val clipboard = LocalClipboardManager.current

    var currentStep by remember { mutableIntStateOf(0) }
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var copiedOnePaste by remember { mutableStateOf(false) }
    var copiedAgy by remember { mutableStateOf(false) }
    var copiedOpenCode by remember { mutableStateOf(false) }

    val storageTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) onStorageTreeGranted(uri)
    }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onRefreshPermissions()
    }

    BackHandler(enabled = currentStep > 0) {
        currentStep = (currentStep - 1).coerceAtLeast(0)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        ObsidianAtmosphereBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = NexaSpacing.screenHorizontal)
        ) {
            // Top Wizard Header & Step Progress Indicator
            Spacer(Modifier.height(NexaSpacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NEXA SETUP WIZARD · STEP ${currentStep + 1} OF $TOTAL_SETUP_STEPS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stepTitle(currentStep),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = onCompleteSetup,
                    modifier = Modifier
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("setup_skip_button")
                ) {
                    Text("Skip")
                }
            }

            Spacer(Modifier.height(NexaSpacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(TOTAL_SETUP_STEPS) { idx ->
                    val filled = idx <= currentStep
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(NexaRadius.pill))
                            .background(
                                if (filled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }

            Spacer(Modifier.height(NexaSpacing.md))

            // Main Step Content
            Box(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = currentStep,
                    transitionSpec = {
                        fadeIn(tween(uiConfig.navDurationMs)) togetherWith fadeOut(tween(uiConfig.navDurationMs))
                    },
                    label = "setup_step_transition"
                ) { step ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = NexaSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
                    ) {
                        when (step) {
                            0 -> {
                                item {
                                    BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "SELAMAT DATANG DI NEXA AGENT HUB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Cara Pakai Aplikasi dalam 1 Menit",
                                            style = MaterialTheme.typography.headlineSmall
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Nexa membantu kamu menyuruh tim AI (Squad) untuk memeriksa kode, mengelola file proyek, dan menjalankan perintah Termux/Linux langsung dari HP Android 14.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                item {
                                    PrecisionSectionGroup {
                                        TourHintRow(
                                            icon = Icons.AutoMirrored.Outlined.Chat,
                                            title = "1. Di mana tempat Chat & Suruh Agent?",
                                            subtitle = "Di halaman Home, ketuk tombol biru/oranye 'Mulai Chat dengan Agent'. Atau buka tab Projects → pilih proyek → tab Chat untuk langsung berbincang dan memberi perintah."
                                        )
                                        PrecisionHairlineDivider()
                                        TourHintRow(
                                            icon = Icons.Outlined.Groups,
                                            title = "2. Untuk apa menu Squad (Teams)?",
                                            subtitle = "Squad adalah tim AI berisi beberapa peran (Coordinator, Developer, Reviewer, Tester) yang bekerja bersama membagi tugas. Ketuk 'Chat dengan Squad Ini' untuk langsung menyuruh mereka."
                                        )
                                        PrecisionHairlineDivider()
                                        TourHintRow(
                                            icon = Icons.Outlined.Shield,
                                            title = "3. Mode Izin Agent (Sandboxed · Ask First · Full Access)",
                                            subtitle = "Sandboxed: hanya baca/audit di folder proyek. Ask First: minta izin dulu sebelum ubah file/CLI. Full Access: jalan cepat otomatis untuk aksi rutin (password/OTP tetap disembunyikan)."
                                        )
                                        PrecisionHairlineDivider()
                                        TourHintRow(
                                            icon = Icons.Outlined.DeleteOutline,
                                            title = "4. Hapus Data & Kendali Stop All",
                                            subtitle = "Kamu bisa hapus Project, Squad, Chat, atau Task kapan saja lewat ikon tempat sampah. Di tab Activity kamu bisa setujui aksi agent, atau tekan Stop All untuk menghentikan semua seketika."
                                        )
                                    }
                                }
                                item {
                                    Text(
                                        text = "Kamu bisa membuka panduan ini lagi kapan saja lewat tombol tanda tanya (?) di pojok kanan atas Home.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            1 -> {
                                item {
                                    Text(
                                        text = "Grant core Android 14 permissions so agents can read/write your chosen workspace folder, show approval alerts, and stay active without Android Doze termination.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                item {
                                    PermissionsAndStorageCard(
                                        snapshot = permissionSnapshot,
                                        onRequestStorageFolder = { storageTreeLauncher.launch(null) },
                                        onRequestNotifications = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                runtimePermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                onOpenAppSettings()
                                            }
                                        },
                                        onRequestTermuxPermission = {
                                            runtimePermissionLauncher.launch(TermuxEnvironmentDetector.PERMISSION_RUN_COMMAND)
                                        },
                                        onRequestShizukuPermission = {
                                            runtimePermissionLauncher.launch(ElevatedBridgeManager.SHIZUKU_PERMISSION)
                                        },
                                        onOpenAccessibilityDisclosure = { showAccessibilityDisclosure = true },
                                        onOpenBatterySettings = onOpenBatterySettings,
                                        onOpenAppSettings = onOpenAppSettings
                                    )
                                }
                                if (permissionSnapshot.accessibilityConnected) {
                                    item {
                                        BentoTile(highlighted = !accessibilityState.paused, modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("Arm Accessibility UI Assist", style = MaterialTheme.typography.titleSmall)
                                                    Text(
                                                        text = if (accessibilityState.paused) {
                                                            "Connected in Android Settings, currently PAUSED for safety. Turn switch ON to arm for approved tasks."
                                                        } else {
                                                            "Armed & ready for user-approved semantic UI actions (passwords & OTP masked)."
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Spacer(Modifier.width(NexaSpacing.xs))
                                                Switch(
                                                    checked = !accessibilityState.paused,
                                                    onCheckedChange = { armed -> onToggleAccessibilityPaused(!armed) },
                                                    modifier = Modifier.testTag("setup_arm_accessibility_switch")
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            2 -> {
                                item {
                                    BentoTile(highlighted = bridgeHealth.connected, modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Termux Loopback Bridge", style = MaterialTheme.typography.titleMedium)
                                                Text(
                                                    text = "127.0.0.1:${settings.bridgePort} · Local only · Bearer auth",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            StatusDotLabel(
                                                label = if (bridgeHealth.connected) "Connected" else "Waiting",
                                                color = if (bridgeHealth.connected) nexaColors.success else nexaColors.warning
                                            )
                                        }
                                        Spacer(Modifier.height(NexaSpacing.xs))
                                        Text(
                                            text = if (bridgeHealth.connected) {
                                                "Connected on ${bridgeHealth.arch ?: "ARM64"}! Git: ${if (bridgeHealth.git.installed) "Ready" else "Missing"}, proot-distro: ${if (bridgeHealth.prootDistro.installed) "Ready" else "Not installed"}."
                                            } else {
                                                termuxStatus.diagnosticsSummary
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                item {
                                    PrecisionSectionGroup {
                                        Column(
                                            modifier = Modifier.padding(NexaSpacing.md),
                                            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                                        ) {
                                            Text("4-Step Quick Tutorial", style = MaterialTheme.typography.titleSmall)
                                            TutorialStepLine("1", "Install Termux from F-Droid or GitHub (avoid the outdated Play Store build).")
                                            TutorialStepLine("2", "Tap 'Copy 1-Paste Full Setup' below. It configures allow-external-apps, installs python & git, writes nexa_termux_bridge.py, creates start.sh, and starts the bridge.")
                                            TutorialStepLine("3", "Open Termux, long-press → Paste → Enter. Wait until it prints: 'Nexa Termux Bridge listening on http://127.0.0.1:${settings.bridgePort}'.")
                                            TutorialStepLine("4", "Switch back here and tap 'Probe Connection' — status turns green Connected!")
                                        }
                                    }
                                }
                                item {
                                    val onePaste = remember(settings.bridgePort) { onGetBridgeOnePasteInstaller() }
                                    Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                                        Button(
                                            onClick = {
                                                onOneClickSetupLoopback { script ->
                                                    clipboard.setText(AnnotatedString(script))
                                                    copiedOnePaste = true
                                                }
                                            },
                                            shape = RoundedCornerShape(NexaRadius.pill),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                                .testTag("one_click_setup_loopback_button")
                                        ) {
                                            Icon(
                                                imageVector = if (bridgeHealth.connected) Icons.Outlined.Check else Icons.Outlined.RocketLaunch,
                                                contentDescription = null,
                                                modifier = Modifier.size(NexaIconSize.xs)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                if (bridgeHealth.connected) {
                                                    "Loopback Aktif (127.0.0.1:${settings.bridgePort}) · Ketuk untuk Re-Sync"
                                                } else {
                                                    "1-Click Setup & Aktifkan Loopback"
                                                }
                                            )
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(onePaste))
                                                copiedOnePaste = true
                                            },
                                            shape = RoundedCornerShape(NexaRadius.pill),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                                .testTag("setup_copy_one_paste_button")
                                        ) {
                                            Icon(
                                                imageVector = if (copiedOnePaste) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(NexaIconSize.xs)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                if (copiedOnePaste) {
                                                    "Copied! (${onePaste.length} chars · Paste in Termux)"
                                                } else {
                                                    "Copy 1-Paste Setup (${onePaste.length} chars · Gboard Safe)"
                                                }
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                                        ) {
                                            if (termuxStatus.isTermuxInstalled) {
                                                OutlinedButton(
                                                    onClick = onLaunchTermux,
                                                    shape = RoundedCornerShape(NexaRadius.pill),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                                ) {
                                                    Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Open Termux", maxLines = 1)
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = onRefreshBridge,
                                                shape = RoundedCornerShape(NexaRadius.pill),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                                    .testTag("setup_probe_bridge_button")
                                            ) {
                                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                                                Spacer(Modifier.width(4.dp))
                                                Text(if (bridgeHealth.connected) "Connected" else "Probe", maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }

                            3 -> {
                                item {
                                    Text(
                                        text = "Standard Termux uses Android Bionic libc. If you want to run Linux glibc AI CLIs (Remotion/Chromium, Playwright, Claude Code, Codex, apt packages) on Android 14 without root, install Debian or Ubuntu via proot-distro.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                item {
                                    LinuxDistroEnvironmentCard(
                                        settings = settings,
                                        bridgeHealth = bridgeHealth,
                                        onSetLinuxEnvironmentMode = onSetLinuxEnvironmentMode,
                                        onGetLinuxDistroSetupGuide = onGetLinuxDistroSetupGuide
                                    )
                                }
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                                    ) {
                                        if (termuxStatus.isTermuxInstalled) {
                                            OutlinedButton(
                                                onClick = onLaunchTermux,
                                                shape = RoundedCornerShape(NexaRadius.pill),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                            ) {
                                                Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Open Termux", maxLines = 1)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = onRefreshBridge,
                                            shape = RoundedCornerShape(NexaRadius.pill),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                        ) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Re-Probe Distros", maxLines = 1)
                                        }
                                    }
                                }
                            }

                            4 -> {
                                item {
                                    BentoTile(modifier = Modifier.fillMaxWidth()) {
                                        Text("Detected Local Runtimes", style = MaterialTheme.typography.titleSmall)
                                        Spacer(Modifier.height(NexaSpacing.xs))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StatusChip(
                                                label = if (bridgeHealth.git.installed) "Git OK" else "Git",
                                                color = if (bridgeHealth.git.installed) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            StatusChip(
                                                label = if (bridgeHealth.agy.installed) "Antigravity OK" else "Antigravity",
                                                color = if (bridgeHealth.agy.installed) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            StatusChip(
                                                label = if (bridgeHealth.opencode.installed) "OpenCode OK" else "OpenCode",
                                                color = if (bridgeHealth.opencode.installed) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(NexaSpacing.xs))
                                        Text(
                                            text = "Agents can also self-install shared CLI tools (Remotion, Rea, FFmpeg, npm/pip/apt packages) on demand with Tier 3 approval — once Agent 1 installs a tool, all agents share it automatically.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                item {
                                    val agyGuide = remember { onGetAntigravityGuide() }
                                    BentoTile(modifier = Modifier.fillMaxWidth()) {
                                        TerminalOutputBlock(title = "Antigravity CLI (agy acp · ARM64)", stdout = agyGuide)
                                        Spacer(Modifier.height(NexaSpacing.xs))
                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(agyGuide))
                                                copiedAgy = true
                                            },
                                            shape = RoundedCornerShape(NexaRadius.pill),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (copiedAgy) "Copied Antigravity Guide" else "Copy Antigravity Setup")
                                        }
                                    }
                                }
                                item {
                                    val ocGuide = remember { onGetOpenCodeGuide() }
                                    BentoTile(modifier = Modifier.fillMaxWidth()) {
                                        TerminalOutputBlock(title = "OpenCode CLI (opencode acp · No Forced Login)", stdout = ocGuide)
                                        Spacer(Modifier.height(NexaSpacing.xs))
                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(ocGuide))
                                                copiedOpenCode = true
                                            },
                                            shape = RoundedCornerShape(NexaRadius.pill),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (copiedOpenCode) "Copied OpenCode Guide" else "Copy OpenCode Setup")
                                        }
                                    }
                                }
                            }

                            else -> {
                                item {
                                    BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                                        Text("Pilih Mode Izin Agent", style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = settings.agentPermissionPreset.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(NexaSpacing.sm))
                                        SegmentedCapsuleBar(
                                            labels = AgentPermissionPreset.entries.map { it.shortLabel },
                                            selectedIndex = settings.agentPermissionPreset.ordinal,
                                            onSelect = { idx -> onSetAgentPermissionPreset(AgentPermissionPreset.entries[idx]) },
                                            tagPrefix = "setup_permission_preset"
                                        )
                                    }
                                }
                                item {
                                    Text(
                                        text = "Detail Mode Perangkat (Mode A–D): ketuk untuk pilih, atau tekan lama kartu untuk penjelasan lengkap.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                item {
                                    DeviceAccessModeGrid(
                                        selectedMode = settings.deviceAccessMode,
                                        onSelectMode = onSetDeviceAccessMode,
                                        tagPrefix = "setup_access_mode"
                                    )
                                }
                                item {
                                    PrecisionSectionGroup {
                                        TourHintRow(
                                            icon = Icons.Outlined.FolderOpen,
                                            title = "Projects → Chat & Plan",
                                            subtitle = "Open any project workspace to chat with Coordinator & worker agents, audit code, browse files, or run commands."
                                        )
                                        PrecisionHairlineDivider()
                                        TourHintRow(
                                            icon = Icons.Outlined.Groups,
                                            title = "Teams → Squads, Tools, Skills & Prompts",
                                            subtitle = "Configure multi-agent squads, add/share CLI tools (Remotion, Rea, FFmpeg), download SKILL.md playbooks, and set global prompts."
                                        )
                                        PrecisionHairlineDivider()
                                        TourHintRow(
                                            icon = Icons.Outlined.NotificationsActive,
                                            title = "Activity → Approvals & Live Device View",
                                            subtitle = "Approve Tier 2/3 tool requests, capture Android 14 MediaProjection screenshots, inspect UI tree, or Stop All anytime."
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Wizard Navigation Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = NexaSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (currentStep > 0) {
                    OutlinedButton(
                        onClick = { currentStep -= 1 },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("setup_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(4.dp))
                        Text("Back")
                    }
                }
                Button(
                    onClick = {
                        if (currentStep < TOTAL_SETUP_STEPS - 1) {
                            currentStep += 1
                        } else {
                            onCompleteSetup()
                        }
                    },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag(if (currentStep < TOTAL_SETUP_STEPS - 1) "setup_next_button" else "setup_finish_button")
                ) {
                    if (currentStep < TOTAL_SETUP_STEPS - 1) {
                        Text("Next: ${stepTitle(currentStep + 1)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    } else {
                        Icon(Icons.Outlined.RocketLaunch, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text("Enter Nexa Workspace")
                    }
                }
            }
        }
    }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            title = { Text("Accessibility Service Disclosure") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Review what 'Nexa Agent Hub Device Assistant' can do before enabling it in Android Settings:",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text("• Inspects accessible UI labels and hierarchy ONLY during an active user-authorized task.", style = MaterialTheme.typography.bodySmall)
                    Text("• Performs semantic taps, scrolling, and Back navigation only when approved.", style = MaterialTheme.typography.bodySmall)
                    Text("• Starts PAUSED by default and masks password, PIN, and OTP fields.", style = MaterialTheme.typography.bodySmall)
                    Text("• Never collects screen content in the background.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(onClick = {
                    showAccessibilityDisclosure = false
                    onOpenAccessibilitySettings()
                }) { Text("Open Android Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityDisclosure = false }) { Text("Cancel") }
            }
        )
    }
}

private fun stepTitle(step: Int): String = when (step) {
    0 -> "Cara Menggunakan Nexa"
    1 -> "Android 14 Permissions"
    2 -> "Termux Loopback Bridge"
    3 -> "Linux Environment"
    4 -> "AI Runtimes & Tools"
    else -> "Izin Agent & Siap Pakai"
}

@Composable
private fun TutorialStepLine(number: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TourHintRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(NexaIconSize.sm)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
