package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.SavedVaultSummary
import com.example.ui.LoadedRestoreVault
import com.example.ui.NetVaultUiState
import com.example.ui.components.CheckableIconBadge
import com.example.ui.components.KeyValueMonospaceRow
import com.example.ui.components.TelemetryBadge
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.DateFormat
import java.util.Date

@Composable
fun RestoreScreen(
    state: NetVaultUiState,
    onUploadVaultFile: () -> Unit,
    onSelectSavedVault: (SavedVaultSummary) -> Unit,
    onInspectLoadedJson: () -> Unit,
    onAttachLoadedWifiPassphrase: (ssid: String, passphrase: String) -> Unit,
    onApplyWifiToSystem: () -> Unit,
    onApplyWifiSuggestions: () -> Unit,
    onApplySecureSettings: () -> Unit,
    onCopyText: (label: String, value: String) -> Unit,
    onToggleGuidedStep: (stepId: String) -> Unit,
    onOpenInternetPanel: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenWirelessSettings: () -> Unit,
    onOpenApnSettings: () -> Unit,
    onOpenVpnSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var attachPassTargetSsid by remember { mutableStateOf<String?>(null) }
    val loaded = state.loadedRestore

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            UploadVaultHeaderCard(
                savedVaults = state.savedVaults,
                onUploadVaultFile = onUploadVaultFile,
                onSelectSavedVault = onSelectSavedVault
            )
        }

        if (loaded == null) {
            item {
                EmptyRestoreGuideCard(onUploadVaultFile = onUploadVaultFile)
            }
        } else {
            item {
                LoadedVaultSummaryCard(
                    loaded = loaded,
                    onInspectJson = onInspectLoadedJson
                )
            }

            item {
                LiveComparisonDiffCard(
                    loaded = loaded,
                    state = state
                )
            }

            item {
                DirectWifiRestoreCard(
                    loaded = loaded,
                    onAttachPassphrase = { ssid -> attachPassTargetSsid = ssid },
                    onSaveWifiToSystem = onApplyWifiToSystem,
                    onApplySuggestions = onApplyWifiSuggestions
                )
            }

            item {
                DirectSystemConfigCard(
                    loaded = loaded,
                    hasWriteSecureSettings = state.permissions.hasWriteSecureSettings,
                    adbHelperCommand = state.adbHelperCommand,
                    onApplySecureSettings = onApplySecureSettings,
                    onCopyAdb = { cmd -> onCopyText("ADB Command", cmd) }
                )
            }

            item {
                Text(
                    text = "Guided System Settings Restore",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    text = "Tap Copy, open the system screen, and check off each restored setting.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Guided Step 1: Private DNS
            val ip = loaded.snapshot.ipAndDns
            item {
                val dnsValue = if (!ip.privateDnsHostname.isNullOrBlank()) {
                    "${ip.privateDnsMode} (${ip.privateDnsHostname})"
                } else {
                    ip.privateDnsMode
                }
                GuidedRestoreStepCard(
                    stepId = "private_dns",
                    title = "Private DNS Configuration",
                    value = dnsValue,
                    copyValue = ip.privateDnsHostname ?: ip.privateDnsMode,
                    actionLabel = "Open Network Settings",
                    icon = Icons.Rounded.Dns,
                    done = "private_dns" in state.completedGuidedSteps,
                    onToggleDone = { onToggleGuidedStep("private_dns") },
                    onCopy = { onCopyText("Private DNS", ip.privateDnsHostname ?: ip.privateDnsMode) },
                    onOpenSettings = onOpenWirelessSettings
                )
            }

            // Guided Step 2: Proxy & DNS Servers
            if (!ip.httpProxyHost.isNullOrBlank() || ip.dnsServers.isNotEmpty()) {
                item {
                    val proxyAndDns = buildString {
                        if (!ip.httpProxyHost.isNullOrBlank()) {
                            append("Proxy: ${ip.httpProxyHost}:${ip.httpProxyPort ?: 8080}")
                        }
                        if (ip.dnsServers.isNotEmpty()) {
                            if (isNotEmpty()) append("\n")
                            append("DNS: ${ip.dnsServers.joinToString(", ")}")
                        }
                    }
                    GuidedRestoreStepCard(
                        stepId = "proxy_dns",
                        title = "HTTP Proxy & Static DNS",
                        value = proxyAndDns,
                        copyValue = ip.httpProxyHost?.let { "$it:${ip.httpProxyPort ?: 8080}" }
                            ?: ip.dnsServers.joinToString(", "),
                        actionLabel = "Open Wi-Fi Settings",
                        icon = Icons.Rounded.Wifi,
                        done = "proxy_dns" in state.completedGuidedSteps,
                        onToggleDone = { onToggleGuidedStep("proxy_dns") },
                        onCopy = {
                            onCopyText(
                                "Proxy / DNS",
                                ip.httpProxyHost?.let { "$it:${ip.httpProxyPort ?: 8080}" }
                                    ?: ip.dnsServers.joinToString(", ")
                            )
                        },
                        onOpenSettings = onOpenWifiSettings
                    )
                }
            }

            // Guided Step 3: Mobile Data & APN
            val cell = loaded.snapshot.cellular
            item {
                val apnSummary = buildString {
                    append("Carrier: ${cell.carrierName ?: "Unknown"} (${cell.mccMnc ?: "N/A"})")
                    if (cell.customApnEntries.isNotEmpty()) {
                        cell.customApnEntries.forEach { apn ->
                            append("\nAPN [${apn.name}]: ${apn.apn}")
                            if (!apn.proxy.isNullOrBlank()) append(" (${apn.proxy}:${apn.port ?: ""})")
                        }
                    }
                }
                val copyVal = cell.customApnEntries.firstOrNull()?.apn ?: cell.carrierName ?: "APN"
                GuidedRestoreStepCard(
                    stepId = "apn_mobile",
                    title = "Mobile Data & APN Profiles",
                    value = apnSummary,
                    copyValue = copyVal,
                    actionLabel = "Open APN Settings",
                    icon = Icons.Rounded.CellTower,
                    done = "apn_mobile" in state.completedGuidedSteps,
                    onToggleDone = { onToggleGuidedStep("apn_mobile") },
                    onCopy = { onCopyText("APN", copyVal) },
                    onOpenSettings = onOpenApnSettings
                )
            }

            // Guided Step 4: VPN (if previously active)
            if (loaded.snapshot.systemToggles.vpnActive) {
                item {
                    val vpnIf = loaded.snapshot.systemToggles.vpnInterface ?: "VPN Tunnel"
                    GuidedRestoreStepCard(
                        stepId = "vpn_tunnel",
                        title = "VPN Configuration",
                        value = "Previously active on $vpnIf",
                        copyValue = vpnIf,
                        actionLabel = "Open VPN Settings",
                        icon = Icons.Rounded.VpnLock,
                        done = "vpn_tunnel" in state.completedGuidedSteps,
                        onToggleDone = { onToggleGuidedStep("vpn_tunnel") },
                        onCopy = { onCopyText("VPN Interface", vpnIf) },
                        onOpenSettings = onOpenVpnSettings
                    )
                }
            }

            // Guided Step 5: Bluetooth Pairings
            if (loaded.snapshot.bluetoothDevices.isNotEmpty()) {
                item {
                    val btList = loaded.snapshot.bluetoothDevices.joinToString("\n") {
                        "• ${it.name} (${it.deviceCategory}) [${it.address}]"
                    }
                    GuidedRestoreStepCard(
                        stepId = "bluetooth_pair",
                        title = "Re-Pair Bluetooth Devices (${loaded.snapshot.bluetoothDevices.size})",
                        value = btList,
                        copyValue = loaded.snapshot.bluetoothDevices.joinToString(", ") { it.name },
                        actionLabel = "Open Bluetooth Settings",
                        icon = Icons.Rounded.Bluetooth,
                        done = "bluetooth_pair" in state.completedGuidedSteps,
                        onToggleDone = { onToggleGuidedStep("bluetooth_pair") },
                        onCopy = {
                            onCopyText(
                                "Bluetooth List",
                                loaded.snapshot.bluetoothDevices.joinToString(", ") { "${it.name} (${it.address})" }
                            )
                        },
                        onOpenSettings = onOpenBluetoothSettings
                    )
                }
            }

            // Quick Connectivity Panel shortcut
            item {
                OutlinedButton(
                    onClick = onOpenInternetPanel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_internet_panel_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Android Quick Internet Panel")
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    attachPassTargetSsid?.let { ssid ->
        val currentPass = loaded?.snapshot?.wifiProfiles?.firstOrNull { it.ssid == ssid }?.passphrase.orEmpty()
        AttachPassphraseDialog(
            ssid = ssid,
            initialPassphrase = currentPass,
            onDismiss = { attachPassTargetSsid = null },
            onSave = { pass ->
                onAttachLoadedWifiPassphrase(ssid, pass)
                attachPassTargetSsid = null
            }
        )
    }
}

@Composable
private fun UploadVaultHeaderCard(
    savedVaults: List<SavedVaultSummary>,
    onUploadVaultFile: () -> Unit,
    onSelectSavedVault: (SavedVaultSummary) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp)
        ) {
            Text(
                text = "Upload & Restore Network Settings",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Load a .netvault file you downloaded before resetting to restore Wi-Fi networks, Private DNS, proxy, and device records.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onUploadVaultFile,
                contentPadding = PaddingValues(vertical = 15.dp, horizontal = 18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("upload_netvault_button")
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Upload .netvault File from Storage")
            }

            if (savedVaults.isNotEmpty()) {
                Text(
                    text = "Or pick a saved local vault:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    savedVaults.take(5).forEach { vault ->
                        AssistChip(
                            onClick = { onSelectSavedVault(vault) },
                            label = { Text(vault.fileName.removeSuffix(".netvault")) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (vault.encrypted) Icons.Rounded.Lock else Icons.Rounded.FileUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyRestoreGuideCard(onUploadVaultFile: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(28.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FileUpload,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "No .netvault File Loaded",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Upload your exported .netvault file to verify its SHA-256 checksum, compare against current settings, and push configurations back to your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalButton(
                onClick = onUploadVaultFile,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Browse Device Files")
            }
        }
    }
}

@Composable
private fun LoadedVaultSummaryCard(
    loaded: LoadedRestoreVault,
    onInspectJson: () -> Unit
) {
    val dateText = remember(loaded.envelope.createdAtEpochMs) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(loaded.envelope.createdAtEpochMs))
    }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                TelemetryBadge(
                    label = "SHA-256 VERIFIED",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    icon = Icons.Rounded.Verified
                )
                IconButton(
                    onClick = onInspectJson,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = "Inspect loaded file JSON")
                }
            }
            Text(
                text = loaded.sourceLabel,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "From ${loaded.envelope.deviceManufacturer} ${loaded.envelope.deviceModel} (Android ${loaded.envelope.androidVersion}) • $dateText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LiveComparisonDiffCard(
    loaded: LoadedRestoreVault,
    state: NetVaultUiState
) {
    val saved = loaded.snapshot
    val live = state.liveSnapshot

    val savedDns = saved.ipAndDns.privateDnsHostname ?: saved.ipAndDns.privateDnsMode
    val liveDns = live.ipAndDns.privateDnsHostname ?: live.ipAndDns.privateDnsMode
    val dnsChanged = !savedDns.equals(liveDns, ignoreCase = true)

    val savedProxy = saved.ipAndDns.httpProxyHost?.let { "$it:${saved.ipAndDns.httpProxyPort ?: 8080}" } ?: "None"
    val liveProxy = live.ipAndDns.httpProxyHost?.let { "$it:${live.ipAndDns.httpProxyPort ?: 8080}" } ?: "None"
    val proxyChanged = savedProxy != liveProxy

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Backup vs. Current Device", style = MaterialTheme.typography.titleMedium)
            }
            KeyValueMonospaceRow(
                label = "Wi-Fi Profiles",
                value = "Backup: ${saved.wifiProfiles.size} | Current: ${live.wifiProfiles.size}",
                highlightDiff = saved.wifiProfiles.size != live.wifiProfiles.size
            )
            KeyValueMonospaceRow(
                label = "Private DNS",
                value = "Backup: $savedDns | Current: $liveDns",
                highlightDiff = dnsChanged
            )
            KeyValueMonospaceRow(
                label = "HTTP Proxy",
                value = "Backup: $savedProxy | Current: $liveProxy",
                highlightDiff = proxyChanged
            )
            KeyValueMonospaceRow(
                label = "Bluetooth Pairings",
                value = "Backup: ${saved.bluetoothDevices.size} | Current: ${live.bluetoothDevices.size}",
                highlightDiff = saved.bluetoothDevices.size != live.bluetoothDevices.size
            )
        }
    }
}

@Composable
private fun DirectWifiRestoreCard(
    loaded: LoadedRestoreVault,
    onAttachPassphrase: (String) -> Unit,
    onSaveWifiToSystem: () -> Unit,
    onApplySuggestions: () -> Unit
) {
    val wifiList = loaded.snapshot.wifiProfiles
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Restore Wi-Fi to System Settings", style = MaterialTheme.typography.titleMedium)
            }

            if (wifiList.isEmpty()) {
                Text(
                    text = "No Wi-Fi profiles were stored in this backup file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                wifiList.forEach { wifi ->
                    val needsKey = wifi.securityType !in listOf("OPEN", "OWE") && wifi.passphrase.isNullOrBlank()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wifi.ssid, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${wifi.securityType} • ${if (needsKey) "Needs password" else "Ready to upload"}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = if (needsKey) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (wifi.securityType !in listOf("OPEN", "OWE")) {
                            IconButton(
                                onClick = { onAttachPassphrase(wifi.ssid) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = if (needsKey) Icons.Rounded.Key else Icons.Rounded.Lock,
                                    contentDescription = "Set password for ${wifi.ssid}",
                                    tint = if (needsKey) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onSaveWifiToSystem,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("apply_wifi_to_system_button")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Wi-Fi to System Settings")
                }

                OutlinedButton(
                    onClick = onApplySuggestions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("apply_wifi_suggestions_button")
                ) {
                    Text("Register as App Wi-Fi Suggestions")
                }
            }
        }
    }
}

@Composable
private fun DirectSystemConfigCard(
    loaded: LoadedRestoreVault,
    hasWriteSecureSettings: Boolean,
    adbHelperCommand: String?,
    onApplySecureSettings: () -> Unit,
    onCopyAdb: (String) -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Direct Global DNS & Proxy Apply", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = if (hasWriteSecureSettings) {
                    "WRITE_SECURE_SETTINGS is granted. Tap below to write Private DNS (${loaded.snapshot.ipAndDns.privateDnsHostname ?: loaded.snapshot.ipAndDns.privateDnsMode}) and Global Proxy directly."
                } else {
                    "Android protects Private DNS & Global Proxy writes unless granted WRITE_SECURE_SETTINGS via ADB, or you can apply them in 10 seconds with the Guided Checklist below."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FilledTonalButton(
                onClick = onApplySecureSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("apply_secure_settings_button")
            ) {
                Text(
                    if (hasWriteSecureSettings) "Apply Private DNS & Proxy Now"
                    else "Attempt Direct Apply / Show ADB Grant"
                )
            }

            if (adbHelperCommand != null) {
                KeyValueMonospaceRow(
                    label = "Optional ADB Grant (Power Users)",
                    value = adbHelperCommand,
                    onCopy = { onCopyAdb(adbHelperCommand) }
                )
            }
        }
    }
}

@Composable
private fun GuidedRestoreStepCard(
    stepId: String,
    title: String,
    value: String,
    copyValue: String,
    actionLabel: String,
    icon: ImageVector,
    done: Boolean,
    onToggleDone: () -> Unit,
    onCopy: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (done) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (done) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guided_step_$stepId")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleDone() }
                    .minimumInteractiveComponentSize()
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                CheckableIconBadge(done = done)
            }

            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onCopy,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy")
                }
                FilledTonalButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .weight(1.4f)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(actionLabel)
                }
            }
        }
    }
}
