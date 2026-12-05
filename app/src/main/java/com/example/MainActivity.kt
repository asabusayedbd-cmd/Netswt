package com.example

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.SavedVaultSummary
import com.example.data.repository.WifiRestoreOutcome
import com.example.ui.AppTab
import com.example.ui.NetVaultViewModel
import com.example.ui.screens.BackupScreen
import com.example.ui.screens.ExportVaultDialog
import com.example.ui.screens.RawJsonPreviewDialog
import com.example.ui.screens.RestoreScreen
import com.example.ui.screens.UnlockVaultDialog
import com.example.ui.screens.VaultsScreen
import com.example.ui.theme.NetVaultTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NetVaultTheme {
                NetVaultApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetVaultApp(viewModel: NetVaultViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showExportDialog by remember { mutableStateOf(false) }
    var pendingVaultToExport by remember { mutableStateOf<SavedVaultSummary?>(null) }

    // SAF CreateDocument for downloading live snapshot as .netvault
    val createVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.completeExternalDownload(uri)
        }
    }

    // SAF CreateDocument for exporting an existing saved vault
    val exportExistingVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val target = pendingVaultToExport
        pendingVaultToExport = null
        if (uri != null && target != null) {
            viewModel.exportExistingVaultToUri(target, uri)
        }
    }

    // SAF OpenDocument for uploading a .netvault file from anywhere
    val openVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importFromExternalUri(uri)
        }
    }

    // Official System Wi-Fi Add Networks launcher (Android 11+)
    val systemWifiAddLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.notifyMessage("Wi-Fi networks saved to Android System Settings.")
        } else {
            viewModel.notifyMessage("Wi-Fi save sheet closed.")
        }
        viewModel.refreshAll()
    }

    // Runtime permissions launcher (Location for SSID, Nearby Wi-Fi, Phone State, Bluetooth Connect)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshAll()
    }

    val requestFullPermissions: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    val copyToClipboard: (String, String) -> Unit = { label, value ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        viewModel.notifyMessage("Copied $label to clipboard.")
    }

    val safeStartActivity: (Intent) -> Unit = { intent ->
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            viewModel.notifyMessage("Could not open that system settings screen on this device.")
        }
    }

    LaunchedEffect(state.statusBannerMessage) {
        val msg = state.statusBannerMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    // Return to primary Backup tab on system back when on secondary tabs
    BackHandler(enabled = state.currentTab != AppTab.BACKUP) {
        viewModel.selectTab(AppTab.BACKUP)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when (state.currentTab) {
                                AppTab.BACKUP -> "NetVault"
                                AppTab.RESTORE -> "Restore Vault"
                                AppTab.VAULTS -> "Saved Vaults"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = state.currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail {
                        AppTab.entries.forEach { tab ->
                            val selected = state.currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tabLabel(tab)
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    val contentModifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)

                    when (state.currentTab) {
                        AppTab.BACKUP -> {
                            BackupScreen(
                                state = state,
                                onRefreshScan = viewModel::refreshAll,
                                onRequestPermissions = requestFullPermissions,
                                onToggleSection = viewModel::setSectionIncluded,
                                onOpenExportDialog = { showExportDialog = true },
                                onInspectRawJson = viewModel::inspectLiveSnapshotJson,
                                onAddWifiProfile = viewModel::addCustomWifiProfile,
                                onAttachPassphrase = viewModel::attachPassphraseToSsid,
                                onRemoveCustomWifi = viewModel::removeCustomWifiProfile,
                                onAddApnNote = viewModel::addCustomApnNote,
                                onRemoveApnNote = viewModel::removeCustomApnNote,
                                onCopyText = copyToClipboard,
                                onOpenSystemReset = { safeStartActivity(viewModel.getSystemResetIntent()) },
                                modifier = contentModifier
                            )
                        }
                        AppTab.RESTORE -> {
                            RestoreScreen(
                                state = state,
                                onUploadVaultFile = {
                                    openVaultLauncher.launch(arrayOf("*/*"))
                                },
                                onSelectSavedVault = viewModel::loadSavedVaultIntoRestore,
                                onInspectLoadedJson = viewModel::inspectLoadedRestoreJson,
                                onAttachLoadedWifiPassphrase = viewModel::updateLoadedWifiPassphrase,
                                onApplyWifiToSystem = {
                                    when (val outcome = viewModel.prepareSystemWifiRestore()) {
                                        is WifiRestoreOutcome.SystemSheetIntentReady -> {
                                            runCatching {
                                                systemWifiAddLauncher.launch(outcome.intent)
                                            }.onFailure {
                                                viewModel.applyWifiSuggestionsToSystem()
                                            }
                                        }
                                        is WifiRestoreOutcome.SuggestionsApplied -> {
                                            viewModel.notifyMessage(outcome.message)
                                        }
                                        is WifiRestoreOutcome.NeedsPassphraseOrUnsupported -> {
                                            viewModel.notifyMessage(outcome.message)
                                        }
                                    }
                                },
                                onApplyWifiSuggestions = viewModel::applyWifiSuggestionsToSystem,
                                onApplySecureSettings = viewModel::applySecureSystemSettings,
                                onCopyText = copyToClipboard,
                                onToggleGuidedStep = viewModel::toggleGuidedStepDone,
                                onOpenInternetPanel = { safeStartActivity(viewModel.getInternetPanelIntent()) },
                                onOpenWifiSettings = { safeStartActivity(viewModel.getWifiSettingsIntent()) },
                                onOpenWirelessSettings = { safeStartActivity(viewModel.getWirelessSettingsIntent()) },
                                onOpenApnSettings = { safeStartActivity(viewModel.getApnSettingsIntent()) },
                                onOpenVpnSettings = { safeStartActivity(viewModel.getVpnSettingsIntent()) },
                                onOpenBluetoothSettings = { safeStartActivity(viewModel.getBluetoothSettingsIntent()) },
                                modifier = contentModifier
                            )
                        }
                        AppTab.VAULTS -> {
                            VaultsScreen(
                                vaults = state.savedVaults,
                                onGoToBackup = { viewModel.selectTab(AppTab.BACKUP) },
                                onLoadIntoRestore = viewModel::loadSavedVaultIntoRestore,
                                onDownloadCopy = { vault ->
                                    pendingVaultToExport = vault
                                    exportExistingVaultLauncher.launch(vault.fileName)
                                },
                                onShareVault = { vault ->
                                    val shareIntent = Intent.createChooser(
                                        viewModel.getShareIntent(vault),
                                        "Share ${vault.fileName}"
                                    )
                                    safeStartActivity(shareIntent)
                                },
                                onInspectVault = viewModel::inspectSavedVaultJson,
                                onDeleteVault = viewModel::deleteSavedVault,
                                modifier = contentModifier
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        val defaultName = remember { viewModel.suggestDefaultFilename() }
        ExportVaultDialog(
            defaultFileName = defaultName,
            onDismiss = { showExportDialog = false },
            onDownloadExternal = { fileName, encrypt, passphrase ->
                showExportDialog = false
                viewModel.prepareExportDraft(fileName, encrypt, passphrase)
                val safeName = if (fileName.endsWith(".netvault")) fileName else "$fileName.netvault"
                createVaultLauncher.launch(safeName)
            },
            onSaveLocalOnly = { fileName, encrypt, passphrase ->
                showExportDialog = false
                viewModel.saveVaultOnlyLocally(fileName, encrypt, passphrase)
            }
        )
    }

    state.pendingEncrypted?.let { pending ->
        UnlockVaultDialog(
            fileName = pending.sourceLabel,
            onDismiss = viewModel::dismissPendingEncrypted,
            onUnlock = viewModel::unlockPendingVault
        )
    }

    if (state.rawJsonPreviewTitle != null && state.rawJsonPreviewBody != null) {
        RawJsonPreviewDialog(
            title = state.rawJsonPreviewTitle!!,
            jsonBody = state.rawJsonPreviewBody!!,
            onCopy = { copyToClipboard(state.rawJsonPreviewTitle!!, state.rawJsonPreviewBody!!) },
            onDismiss = viewModel::dismissJsonPreview
        )
    }
}

private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.BACKUP -> "Backup"
    AppTab.RESTORE -> "Restore"
    AppTab.VAULTS -> "Vaults"
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.BACKUP -> if (selected) Icons.Rounded.CloudDownload else Icons.Outlined.CloudDownload
    AppTab.RESTORE -> if (selected) Icons.Rounded.SettingsBackupRestore else Icons.Outlined.SettingsBackupRestore
    AppTab.VAULTS -> if (selected) Icons.Rounded.FolderZip else Icons.Outlined.FolderZip
}
