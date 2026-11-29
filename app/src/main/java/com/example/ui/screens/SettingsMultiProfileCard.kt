package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.example.core.preferences.NexaSettings
import com.example.ui.components.BentoTile
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

@Composable
fun MultiProfileAccountsCard(
    settings: NexaSettings,
    isTermuxInstalled: Boolean,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (String) -> Unit,
    onRemoveProfile: (String) -> Unit,
    onGetProfileLoginCommand: (String) -> String,
    onLaunchTermux: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    val clipboard = LocalClipboardManager.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showLoginGuideDialog by remember { mutableStateOf(false) }
    var copiedLogin by remember(settings.activeProfileId) { mutableStateOf(false) }

    val activeId = settings.activeProfileId
    val isolatedPath = if (activeId == "default") {
        "~/.config (Standard Termux Home)"
    } else {
        "~/.nexa-profiles/$activeId/config"
    }

    BentoTile(highlighted = activeId != "default", modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Multi-Account Profiles (XDG)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Manual isolated CLI accounts · zero credential scraping",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusDotLabel(
                label = activeId,
                color = if (activeId == "default") MaterialTheme.colorScheme.primary else nexaColors.success
            )
        }

        Spacer(Modifier.height(NexaSpacing.xs))
        Text(
            text = "Active config dir: $isolatedPath",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(Modifier.height(NexaSpacing.sm))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            settings.savedProfiles.forEach { profileId ->
                val selected = profileId == activeId
                Surface(
                    shape = RoundedCornerShape(NexaRadius.pill),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        NexaBorder.hairline,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .clickable { onSelectProfile(profileId) }
                        .testTag("profile_chip_$profileId")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Outlined.Check else Icons.Outlined.Person,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = profileId,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                        if (profileId != "default") {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Remove profile $profileId",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onRemoveProfile(profileId) }
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(NexaRadius.pill),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(NexaBorder.hairline, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clickable { showAddDialog = true }
                    .testTag("add_profile_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Add profile",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Add",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Spacer(Modifier.height(NexaSpacing.sm))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
        ) {
            OutlinedButton(
                onClick = { showLoginGuideDialog = true },
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    .testTag("profile_login_guide_button")
            ) {
                Icon(Icons.Outlined.Terminal, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                Spacer(Modifier.width(6.dp))
                Text("Sign In '$activeId'", maxLines = 1)
            }
            if (isTermuxInstalled) {
                OutlinedButton(
                    onClick = onLaunchTermux,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) {
                    Icon(Icons.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Termux", maxLines = 1)
                }
            }
        }
    }

    if (showAddDialog) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Create Isolated CLI Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    Text(
                        text = "Each profile gets its own XDG_CONFIG_HOME / DATA / CACHE folder in Termux so you can sign into separate work, personal, or client accounts cleanly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Profile Name (e.g. client-a, studio)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_profile_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onAddProfile(newName)
                            showAddDialog = false
                        }
                    },
                    enabled = newName.isNotBlank()
                ) { Text("Create & Switch") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showLoginGuideDialog) {
        val loginCmd = remember(activeId) { onGetProfileLoginCommand(activeId) }
        AlertDialog(
            onDismissRequest = { showLoginGuideDialog = false },
            title = { Text("Sign In Profile: $activeId") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    Text(
                        text = "Paste these commands in Termux to sign in with an official CLI account isolated strictly inside profile '$activeId'. All future Nexa agent commands automatically reuse this profile while it is selected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TerminalOutputBlock(title = "Isolated XDG Profile ($activeId)", stdout = loginCmd)
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(loginCmd))
                            copiedLogin = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                        Spacer(Modifier.width(6.dp))
                        Text(if (copiedLogin) "Copied! Paste in Termux" else "Copy Profile Login Command")
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showLoginGuideDialog = false }) { Text("Done") }
            }
        )
    }
}
