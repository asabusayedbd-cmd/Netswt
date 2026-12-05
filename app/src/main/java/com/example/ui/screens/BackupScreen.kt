package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.WifiProfileRecord
import com.example.ui.NetVaultUiState
import com.example.ui.components.ExpandableCategoryCard
import com.example.ui.components.KeyValueMonospaceRow
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TelemetryBadge
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun BackupScreen(
    state: NetVaultUiState,
    onRefreshScan: () -> Unit,
    onRequestPermissions: () -> Unit,
    onToggleSection: (wifi: Boolean?, ipDns: Boolean?, cellular: Boolean?, bluetooth: Boolean?) -> Unit,
    onOpenExportDialog: () -> Unit,
    onInspectRawJson: () -> Unit,
    onAddWifiProfile: (ssid: String, security: String, passphrase: String, isHidden: Boolean, isMetered: Boolean) -> Unit,
    onAttachPassphrase: (ssid: String, passphrase: String) -> Unit,
    onRemoveCustomWifi: (ssid: String) -> Unit,
    onAddApnNote: (name: String, apn: String, proxy: String, port: String, apnType: String) -> Unit,
    onRemoveApnNote: (index: Int) -> Unit,
    onCopyText: (label: String, value: String) -> Unit,
    onOpenSystemReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddWifiDialog by remember { mutableStateOf(false) }
    var passphraseTargetSsid by remember { mutableStateOf<String?>(null) }
    var showAddApnDialog by remember { mutableStateOf(false) }

    val snapshot = state.effectiveSnapshotForBackup

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            HeroCaptureBanner(
                transportSummary = snapshot.ipAndDns.transportSummary,
                wifiCount = snapshot.wifiProfiles.size,
                bluetoothCount = snapshot.bluetoothDevices.size,
                hasPrivateDns = !snapshot.ipAndDns.privateDnsHostname.isNullOrBlank(),
                isScanning = state.isScanning,
                onRefresh = onRefreshScan
            )
        }

        if (!state.permissions.allOptionalRuntimeGranted) {
            item {
                PermissionReadinessCard(
                    hasLocation = state.permissions.hasLocationForWifi,
                    hasPhone = state.permissions.hasPhoneState,
                    hasBluetooth = state.permissions.hasBluetoothConnect,
                    onRequestPermissions = onRequestPermissions
                )
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onOpenExportDialog,
                    contentPadding = PaddingValues(vertical = 15.dp, horizontal = 18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("download_netvault_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Download .netvault File",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                FilledTonalButton(
                    onClick = onInspectRawJson,
                    contentPadding = PaddingValues(vertical = 15.dp, horizontal = 14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("inspect_live_json_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = "Inspect raw .netvault JSON",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 1. Wi-Fi Category
        item {
            val wifiSubtitle = when {
                snapshot.wifiProfiles.isEmpty() -> "No active Wi-Fi captured — add networks manually"
                else -> "${snapshot.wifiProfiles.size} profile(s) • ${snapshot.wifiProfiles.count { !it.passphrase.isNullOrBlank() }} with key"
            }
            ExpandableCategoryCard(
                title = "Wi-Fi Networks & Credentials",
                subtitle = wifiSubtitle,
                icon = Icons.Rounded.Wifi,
                accentColor = MaterialTheme.colorScheme.primary,
                included = state.includeWifi,
                onIncludeChanged = { onToggleSection(it, null, null, null) },
                initiallyExpanded = true,
                testTag = "category_wifi"
            ) {
                if (snapshot.wifiProfiles.isEmpty()) {
                    Text(
                        text = "Connect to Wi-Fi or tap below to add Wi-Fi credentials before resetting network settings.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    snapshot.wifiProfiles.forEach { wifi ->
                        WifiProfileItemCard(
                            profile = wifi,
                            onAttachPassphrase = { passphraseTargetSsid = wifi.ssid },
                            onRemoveCustom = if (wifi.source == WifiProfileRecord.SOURCE_USER) {
                                { onRemoveCustomWifi(wifi.ssid) }
                            } else null
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showAddWifiDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("add_wifi_credential_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Wi-Fi Network & Password")
                }
            }
        }

        // 2. IP, DNS & Proxy Category
        item {
            val dnsCount = snapshot.ipAndDns.dnsServers.size
            val privateDnsLabel = snapshot.ipAndDns.privateDnsHostname ?: snapshot.ipAndDns.privateDnsMode
            ExpandableCategoryCard(
                title = "IP, DNS & HTTP Proxy",
                subtitle = "Private DNS: $privateDnsLabel • $dnsCount DNS server(s)",
                icon = Icons.Rounded.Dns,
                accentColor = MaterialTheme.colorScheme.secondary,
                included = state.includeIpDns,
                onIncludeChanged = { onToggleSection(null, it, null, null) },
                initiallyExpanded = false,
                testTag = "category_ip_dns"
            ) {
                val ip = snapshot.ipAndDns
                KeyValueMonospaceRow(
                    label = "Interface / Transport",
                    value = "${ip.interfaceName ?: "none"} (${ip.transportSummary})"
                )
                KeyValueMonospaceRow(
                    label = "Private DNS",
                    value = if (!ip.privateDnsHostname.isNullOrBlank()) "${ip.privateDnsMode}: ${ip.privateDnsHostname}" else ip.privateDnsMode,
                    onCopy = {
                        onCopyText("Private DNS", ip.privateDnsHostname ?: ip.privateDnsMode)
                    }
                )
                if (ip.dnsServers.isNotEmpty()) {
                    KeyValueMonospaceRow(
                        label = "Active DNS Servers",
                        value = ip.dnsServers.joinToString(", "),
                        onCopy = { onCopyText("DNS Servers", ip.dnsServers.joinToString(", ")) }
                    )
                }
                if (ip.ipv4Addresses.isNotEmpty()) {
                    KeyValueMonospaceRow(
                        label = "IPv4 Address",
                        value = ip.ipv4Addresses.joinToString(", "),
                        onCopy = { onCopyText("IPv4", ip.ipv4Addresses.joinToString(", ")) }
                    )
                }
                if (ip.gateways.isNotEmpty() || ip.dhcpGateway != null) {
                    KeyValueMonospaceRow(
                        label = "Gateway / Router",
                        value = ip.gateways.firstOrNull() ?: ip.dhcpGateway.orEmpty(),
                        onCopy = { onCopyText("Gateway", ip.gateways.firstOrNull() ?: ip.dhcpGateway.orEmpty()) }
                    )
                }
                KeyValueMonospaceRow(
                    label = "HTTP Proxy",
                    value = if (!ip.httpProxyHost.isNullOrBlank()) "${ip.httpProxyHost}:${ip.httpProxyPort ?: 8080}" else "None configured",
                    onCopy = if (!ip.httpProxyHost.isNullOrBlank()) {
                        { onCopyText("HTTP Proxy", "${ip.httpProxyHost}:${ip.httpProxyPort ?: 8080}") }
                    } else null
                )
            }
        }

        // 3. Cellular & APN Category
        item {
            val cell = snapshot.cellular
            ExpandableCategoryCard(
                title = "Mobile Data, SIM & APN",
                subtitle = "${cell.carrierName ?: "No Carrier"} • ${cell.networkType}",
                icon = Icons.Rounded.CellTower,
                accentColor = MaterialTheme.colorScheme.tertiary,
                included = state.includeCellular,
                onIncludeChanged = { onToggleSection(null, null, it, null) },
                initiallyExpanded = false,
                testTag = "category_cellular"
            ) {
                KeyValueMonospaceRow(
                    label = "Carrier / SIM Operator",
                    value = "${cell.carrierName ?: "Unknown"} (${cell.mccMnc ?: "N/A"})"
                )
                KeyValueMonospaceRow(
                    label = "Network Technology",
                    value = cell.networkType
                )
                KeyValueMonospaceRow(
                    label = "Mobile Data / Roaming",
                    value = "Data: ${boolLabel(cell.isDataEnabled)} | Roaming: ${boolLabel(cell.isDataRoamingEnabled)}"
                )

                cell.customApnEntries.forEachIndexed { idx, apn ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(apn.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "APN: ${apn.apn}${if (!apn.proxy.isNullOrBlank()) " • ${apn.proxy}:${apn.port ?: ""}" else ""}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onRemoveApnNote(idx) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove APN note")
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showAddApnDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Record Custom APN Parameters")
                }
            }
        }

        // 4. System Network Toggles & VPN
        item {
            val flags = snapshot.systemToggles
            ExpandableCategoryCard(
                title = "Radio Toggles & VPN Tunnel",
                subtitle = "Wi-Fi: ${boolLabel(flags.wifiEnabled)} • VPN: ${if (flags.vpnActive) "Active" else "Off"}",
                icon = Icons.Rounded.SettingsInputAntenna,
                accentColor = MaterialTheme.colorScheme.primary,
                initiallyExpanded = false,
                testTag = "category_flags"
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        StatusDotLabel("Wi-Fi Radio", flags.wifiEnabled == true)
                        StatusDotLabel("Mobile Data", flags.mobileDataEnabled == true)
                        StatusDotLabel("Bluetooth Radio", flags.bluetoothEnabled == true)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        StatusDotLabel("VPN Active", flags.vpnActive)
                        StatusDotLabel("Always Wi-Fi Scan", flags.wifiScanAlwaysEnabled == true)
                        StatusDotLabel("Airplane Mode", flags.airplaneModeEnabled == true, activeColor = MaterialTheme.colorScheme.error)
                    }
                }
                if (flags.vpnActive && !flags.vpnInterface.isNullOrBlank()) {
                    KeyValueMonospaceRow(
                        label = "Active VPN Interface",
                        value = flags.vpnInterface
                    )
                }
            }
        }

        // 5. Bluetooth Paired Devices
        item {
            ExpandableCategoryCard(
                title = "Bluetooth Paired Devices",
                subtitle = "${snapshot.bluetoothDevices.size} bonded device(s) saved for reference",
                icon = Icons.Rounded.Bluetooth,
                accentColor = MaterialTheme.colorScheme.secondary,
                included = state.includeBluetooth,
                onIncludeChanged = { onToggleSection(null, null, null, it) },
                initiallyExpanded = false,
                testTag = "category_bluetooth"
            ) {
                if (snapshot.bluetoothDevices.isEmpty()) {
                    Text(
                        text = "No paired Bluetooth devices detected (or grant Bluetooth permission above).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    snapshot.bluetoothDevices.forEach { bt ->
                        KeyValueMonospaceRow(
                            label = "${bt.name} (${bt.deviceCategory})",
                            value = bt.address,
                            onCopy = { onCopyText(bt.name, bt.address) }
                        )
                    }
                }
            }
        }

        // Pre-Reset Action Card
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Ready to Reset Network Settings?",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = "Download your .netvault file first, then open Android System Settings -> Reset options -> Reset Wi-Fi, mobile & Bluetooth. Come back to the Restore tab afterward to upload your file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onOpenSystemReset,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.tertiary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("open_system_reset_button")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Android Reset Settings")
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showAddWifiDialog) {
        AddWifiProfileDialog(
            nearbySsids = state.liveSnapshot.nearbySsids,
            onDismiss = { showAddWifiDialog = false },
            onAdd = { ssid, sec, pass, hidden, metered ->
                onAddWifiProfile(ssid, sec, pass, hidden, metered)
                showAddWifiDialog = false
            }
        )
    }

    passphraseTargetSsid?.let { ssid ->
        val existing = state.wifiPassphraseOverrides[ssid].orEmpty()
        AttachPassphraseDialog(
            ssid = ssid,
            initialPassphrase = existing,
            onDismiss = { passphraseTargetSsid = null },
            onSave = { pass ->
                onAttachPassphrase(ssid, pass)
                passphraseTargetSsid = null
            }
        )
    }

    if (showAddApnDialog) {
        AddApnNoteDialog(
            onDismiss = { showAddApnDialog = false },
            onAdd = { name, apn, proxy, port, apnType ->
                onAddApnNote(name, apn, proxy, port, apnType)
                showAddApnDialog = false
            }
        )
    }
}

@Composable
private fun HeroCaptureBanner(
    transportSummary: String,
    wifiCount: Int,
    bluetoothCount: Int,
    hasPrivateDns: Boolean,
    isScanning: Boolean,
    onRefresh: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_vault_hero_1796439451811),
                contentDescription = "Network vault illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC060B18),
                                Color(0xDD0B132B),
                                Color(0xF50B132B)
                            )
                        )
                    )
            )
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TelemetryBadge(
                        label = "LIVE: $transportSummary",
                        containerColor = Color(0xFF083344),
                        contentColor = Color(0xFF38BDF8),
                        icon = Icons.Rounded.Shield
                    )
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("refresh_live_scan_button")
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF00E5FF)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh live network state",
                                tint = Color(0xFF00E5FF)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Pre-Reset Network Vault",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TelemetryBadge(
                            label = "$wifiCount Wi-Fi",
                            containerColor = Color(0xFF172447),
                            contentColor = Color(0xFFF1F5F9)
                        )
                        TelemetryBadge(
                            label = if (hasPrivateDns) "Private DNS Set" else "Auto DNS",
                            containerColor = Color(0xFF064E3B),
                            contentColor = Color(0xFF6EE7B7)
                        )
                        TelemetryBadge(
                            label = "$bluetoothCount BT",
                            containerColor = Color(0xFF172447),
                            contentColor = Color(0xFFF1F5F9)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionReadinessCard(
    hasLocation: Boolean,
    hasPhone: Boolean,
    hasBluetooth: Boolean,
    onRequestPermissions: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Unlock Full Network Scan",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val missing = buildList {
                    if (!hasLocation) add("Wi-Fi SSID")
                    if (!hasPhone) add("Carrier/SIM")
                    if (!hasBluetooth) add("Bluetooth")
                }
                Text(
                    text = "Grant access to capture ${missing.joinToString(", ")} automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onRequestPermissions,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("grant_permissions_button")
            ) {
                Text("Grant")
            }
        }
    }
}

@Composable
private fun WifiProfileItemCard(
    profile: WifiProfileRecord,
    onAttachPassphrase: () -> Unit,
    onRemoveCustom: (() -> Unit)?
) {
    val hasKey = !profile.passphrase.isNullOrBlank()
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = profile.ssid,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (profile.isCurrentlyConnected) {
                        TelemetryBadge(
                            label = "Connected",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                val metaParts = buildList {
                    add(profile.securityType)
                    profile.frequencyMhz?.let { freq ->
                        add(if (freq > 4900) "5/6 GHz" else "2.4 GHz")
                    }
                    if (hasKey) add("Key attached")
                    else if (profile.securityType !in listOf("OPEN", "OWE")) add("No key attached")
                }
                Text(
                    text = metaParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = if (hasKey) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (profile.securityType !in listOf("OPEN", "OWE")) {
                IconButton(
                    onClick = onAttachPassphrase,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (hasKey) Icons.Rounded.Lock else Icons.Rounded.Key,
                        contentDescription = "Attach Wi-Fi password for ${profile.ssid}",
                        tint = if (hasKey) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (onRemoveCustom != null) {
                IconButton(
                    onClick = onRemoveCustom,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Remove ${profile.ssid}",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

private fun boolLabel(value: Boolean?): String = when (value) {
    true -> "On"
    false -> "Off"
    null -> "Unknown"
}
