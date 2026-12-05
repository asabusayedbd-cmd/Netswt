package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ExportVaultDialog(
    defaultFileName: String,
    onDismiss: () -> Unit,
    onDownloadExternal: (fileName: String, encrypt: Boolean, passphrase: String) -> Unit,
    onSaveLocalOnly: (fileName: String, encrypt: Boolean, passphrase: String) -> Unit
) {
    var fileName by remember { mutableStateOf(defaultFileName) }
    var encrypt by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

    val canProceed = fileName.isNotBlank() && (!encrypt || passphrase.length >= 4)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Export .netvault Backup",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Creates a portable, SHA-256 verified .netvault file ready for network reset.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Backup File Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_filename_input")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Encrypt with Passphrase",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "AES-256-GCM protects Wi-Fi keys & proxy data",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = encrypt,
                        onCheckedChange = { encrypt = it },
                        modifier = Modifier.testTag("export_encrypt_switch")
                    )
                }

                if (encrypt) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Passphrase (min 4 chars)") },
                        singleLine = true,
                        visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                Icon(
                                    imageVector = if (showPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle passphrase visibility"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_passphrase_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onDownloadExternal(fileName, encrypt, passphrase) },
                enabled = canProceed,
                modifier = Modifier.testTag("confirm_download_vault_button")
            ) {
                Text("Download File")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                OutlinedButton(
                    onClick = { onSaveLocalOnly(fileName, encrypt, passphrase) },
                    enabled = canProceed,
                    modifier = Modifier.testTag("save_local_vault_button")
                ) {
                    Text("Save in App")
                }
            }
        }
    )
}

@Composable
fun AddWifiProfileDialog(
    nearbySsids: List<String>,
    onDismiss: () -> Unit,
    onAdd: (ssid: String, security: String, passphrase: String, isHidden: Boolean, isMetered: Boolean) -> Unit
) {
    var ssid by remember { mutableStateOf("") }
    var security by remember { mutableStateOf("WPA2") }
    var passphrase by remember { mutableStateOf("") }
    var isHidden by remember { mutableStateOf(false) }
    var isMetered by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }

    val securities = listOf("WPA2", "WPA3", "OPEN", "OWE")
    val requiresPassword = security == "WPA2" || security == "WPA3"
    val valid = ssid.isNotBlank() && (!requiresPassword || passphrase.length >= 8)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Wi-Fi Credential", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Android hides saved Wi-Fi passwords from apps. Add passwords here so your .netvault file can restore them directly after reset.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (nearbySsids.isNotEmpty()) {
                    Text(
                        text = "Nearby Networks (tap to fill):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        nearbySsids.take(8).forEach { nearby ->
                            FilterChip(
                                selected = ssid == nearby,
                                onClick = { ssid = nearby },
                                label = { Text(nearby) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text("Network Name (SSID)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_wifi_ssid_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    securities.forEach { sec ->
                        FilterChip(
                            selected = security == sec,
                            onClick = { security = sec },
                            label = { Text(sec) }
                        )
                    }
                }

                if (requiresPassword) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Wi-Fi Password (min 8 chars)") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle password"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_wifi_password_input")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Hidden SSID", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Metered Connection", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isMetered, onCheckedChange = { isMetered = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(ssid, security, passphrase, isHidden, isMetered) },
                enabled = valid,
                modifier = Modifier.testTag("confirm_add_wifi_button")
            ) {
                Text("Add to Vault")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AttachPassphraseDialog(
    ssid: String,
    initialPassphrase: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf(initialPassphrase) }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Credential for $ssid", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Attach the Wi-Fi password for \"$ssid\" so it can be written back to Android System Wi-Fi after reset.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Wi-Fi Password") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("attach_passphrase_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(passphrase) },
                enabled = passphrase.length >= 8,
                modifier = Modifier.testTag("confirm_attach_passphrase_button")
            ) {
                Text("Save Password")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddApnNoteDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, apn: String, proxy: String, port: String, apnType: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var apn by remember { mutableStateOf("") }
    var proxy by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var apnType by remember { mutableStateOf("default,supl") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record APN Config", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Save custom carrier APN fields inside your .netvault file so you can re-enter them quickly after resetting mobile settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("APN Name (e.g. Carrier Internet)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apn,
                    onValueChange = { apn = it },
                    label = { Text("APN Host (e.g. internet)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = proxy,
                        onValueChange = { proxy = it },
                        label = { Text("Proxy (optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.width(100.dp)
                    )
                }
                OutlinedTextField(
                    value = apnType,
                    onValueChange = { apnType = it },
                    label = { Text("APN Type") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(name, apn, proxy, port, apnType) },
                enabled = name.isNotBlank() && apn.isNotBlank()
            ) {
                Text("Save APN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun UnlockVaultDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onUnlock: (String) -> Unit
) {
    var passphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text("Unlock Encrypted Vault", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "\"$fileName\" is AES-256-GCM encrypted. Enter your passphrase to inspect and restore settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Vault Passphrase") },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle visibility"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unlock_passphrase_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onUnlock(passphrase) },
                enabled = passphrase.isNotEmpty(),
                modifier = Modifier.testTag("confirm_unlock_vault_button")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RawJsonPreviewDialog(
    title: String,
    jsonBody: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = jsonBody,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {
            TextButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy JSON")
            }
        }
    )
}
