package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.codec.NetVaultCodec
import com.example.data.codec.VaultDecodeResult
import com.example.data.model.ApnBackupNote
import com.example.data.model.NetVaultEnvelope
import com.example.data.model.NetworkSnapshot
import com.example.data.model.SavedVaultSummary
import com.example.data.model.WifiProfileRecord
import com.example.data.repository.NetworkInspectorRepository
import com.example.data.repository.NetworkRestoreRepository
import com.example.data.repository.PermissionReadiness
import com.example.data.repository.SecureSettingsApplyResult
import com.example.data.repository.VaultStorageRepository
import com.example.data.repository.WifiRestoreOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    BACKUP,
    RESTORE,
    VAULTS
}

data class LoadedRestoreVault(
    val sourceLabel: String,
    val envelope: NetVaultEnvelope,
    val snapshot: NetworkSnapshot,
    val rawPrettyJson: String
)

data class PendingEncryptedVault(
    val sourceLabel: String,
    val rawContent: String,
    val envelope: NetVaultEnvelope
)

data class ExportDraftConfig(
    val fileName: String,
    val encrypt: Boolean,
    val passphrase: String
)

data class NetVaultUiState(
    val currentTab: AppTab = AppTab.BACKUP,
    val isScanning: Boolean = false,
    val permissions: PermissionReadiness = PermissionReadiness(
        hasLocationForWifi = false,
        hasNearbyWifi = false,
        hasPhoneState = false,
        hasBluetoothConnect = false,
        hasWriteSecureSettings = false
    ),
    val liveSnapshot: NetworkSnapshot = NetworkSnapshot(capturedAtEpochMs = System.currentTimeMillis()),
    val customWifiAdditions: List<WifiProfileRecord> = emptyList(),
    val wifiPassphraseOverrides: Map<String, String> = emptyMap(),
    val customApnNotes: List<ApnBackupNote> = emptyList(),
    val includeWifi: Boolean = true,
    val includeIpDns: Boolean = true,
    val includeCellular: Boolean = true,
    val includeBluetooth: Boolean = true,
    val exportDraft: ExportDraftConfig? = null,
    val savedVaults: List<SavedVaultSummary> = emptyList(),
    val loadedRestore: LoadedRestoreVault? = null,
    val pendingEncrypted: PendingEncryptedVault? = null,
    val completedGuidedSteps: Set<String> = emptySet(),
    val rawJsonPreviewTitle: String? = null,
    val rawJsonPreviewBody: String? = null,
    val statusBannerMessage: String? = null,
    val adbHelperCommand: String? = null
) {
    val effectiveSnapshotForBackup: NetworkSnapshot
        get() {
            val base = liveSnapshot
            val mergedWifi = if (!includeWifi) {
                emptyList()
            } else {
                val updatedBase = base.wifiProfiles.map { profile ->
                    val overridePass = wifiPassphraseOverrides[profile.ssid]
                    if (!overridePass.isNullOrBlank()) profile.copy(passphrase = overridePass)
                    else profile
                }
                val extras = customWifiAdditions.filter { add ->
                    updatedBase.none { it.ssid.equals(add.ssid, ignoreCase = true) }
                }
                updatedBase + extras
            }

            return base.copy(
                wifiProfiles = mergedWifi,
                ipAndDns = if (includeIpDns) base.ipAndDns else base.ipAndDns.copy(
                    ipv4Addresses = emptyList(),
                    ipv6Addresses = emptyList(),
                    gateways = emptyList(),
                    dnsServers = emptyList(),
                    privateDnsMode = "off",
                    privateDnsHostname = null,
                    httpProxyHost = null,
                    httpProxyPort = null,
                    httpProxyExclusions = emptyList()
                ),
                cellular = if (includeCellular) {
                    base.cellular.copy(customApnEntries = customApnNotes)
                } else {
                    base.cellular.copy(
                        carrierName = null,
                        simOperatorName = null,
                        mccMnc = null,
                        customApnEntries = emptyList()
                    )
                },
                bluetoothDevices = if (includeBluetooth) base.bluetoothDevices else emptyList()
            )
        }
}

class NetVaultViewModel(application: Application) : AndroidViewModel(application) {

    private val inspector = NetworkInspectorRepository(application)
    private val restoreRepo = NetworkRestoreRepository(application)
    private val storageRepo = VaultStorageRepository(application)

    private val _uiState = MutableStateFlow(NetVaultUiState())
    val uiState: StateFlow<NetVaultUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val perms = inspector.checkPermissions()
            val snapshot = inspector.captureLiveSnapshot()
            val vaults = storageRepo.listSavedVaults()
            _uiState.update {
                it.copy(
                    isScanning = false,
                    permissions = perms,
                    liveSnapshot = snapshot,
                    savedVaults = vaults
                )
            }
        }
    }

    fun setSectionIncluded(
        wifi: Boolean? = null,
        ipDns: Boolean? = null,
        cellular: Boolean? = null,
        bluetooth: Boolean? = null
    ) {
        _uiState.update { state ->
            state.copy(
                includeWifi = wifi ?: state.includeWifi,
                includeIpDns = ipDns ?: state.includeIpDns,
                includeCellular = cellular ?: state.includeCellular,
                includeBluetooth = bluetooth ?: state.includeBluetooth
            )
        }
    }

    fun attachPassphraseToSsid(ssid: String, passphrase: String) {
        _uiState.update { state ->
            val updatedMap = state.wifiPassphraseOverrides.toMutableMap()
            if (passphrase.isBlank()) {
                updatedMap.remove(ssid)
            } else {
                updatedMap[ssid] = passphrase
            }
            val updatedAdditions = state.customWifiAdditions.map {
                if (it.ssid == ssid) it.copy(passphrase = passphrase.ifBlank { null }) else it
            }
            state.copy(
                wifiPassphraseOverrides = updatedMap,
                customWifiAdditions = updatedAdditions,
                statusBannerMessage = "Updated Wi-Fi credential for \"$ssid\"."
            )
        }
    }

    fun addCustomWifiProfile(
        ssid: String,
        securityType: String,
        passphrase: String,
        isHidden: Boolean,
        isMetered: Boolean
    ) {
        val cleanSsid = ssid.trim()
        if (cleanSsid.isBlank()) return
        val newRecord = WifiProfileRecord(
            ssid = cleanSsid,
            securityType = securityType,
            passphrase = passphrase.takeIf { it.isNotBlank() && securityType != "OPEN" && securityType != "OWE" },
            isHidden = isHidden,
            isMetered = isMetered,
            isCurrentlyConnected = false,
            source = WifiProfileRecord.SOURCE_USER
        )
        _uiState.update { state ->
            val filtered = state.customWifiAdditions.filterNot {
                it.ssid.equals(cleanSsid, ignoreCase = true)
            }
            state.copy(
                customWifiAdditions = filtered + newRecord,
                statusBannerMessage = "Added \"$cleanSsid\" to pre-reset Wi-Fi vault."
            )
        }
    }

    fun removeCustomWifiProfile(ssid: String) {
        _uiState.update { state ->
            state.copy(
                customWifiAdditions = state.customWifiAdditions.filterNot { it.ssid == ssid }
            )
        }
    }

    fun addCustomApnNote(name: String, apn: String, proxy: String?, port: String?, apnType: String?) {
        if (name.isBlank() || apn.isBlank()) return
        val note = ApnBackupNote(
            name = name.trim(),
            apn = apn.trim(),
            proxy = proxy?.trim()?.takeIf { it.isNotBlank() },
            port = port?.trim()?.takeIf { it.isNotBlank() },
            apnType = apnType?.trim()?.takeIf { it.isNotBlank() }
        )
        _uiState.update { state ->
            state.copy(
                customApnNotes = state.customApnNotes + note,
                statusBannerMessage = "Saved APN record \"${note.name}\" to snapshot."
            )
        }
    }

    fun removeCustomApnNote(index: Int) {
        _uiState.update { state ->
            val mutable = state.customApnNotes.toMutableList()
            if (index in mutable.indices) mutable.removeAt(index)
            state.copy(customApnNotes = mutable)
        }
    }

    fun suggestDefaultFilename(): String = storageRepo.generateDefaultFilename()

    fun prepareExportDraft(fileName: String, encrypt: Boolean, passphrase: String) {
        _uiState.update {
            it.copy(
                exportDraft = ExportDraftConfig(
                    fileName = fileName.ifBlank { storageRepo.generateDefaultFilename() },
                    encrypt = encrypt,
                    passphrase = passphrase
                )
            )
        }
    }

    fun saveVaultOnlyLocally(fileName: String, encrypt: Boolean, passphrase: String) {
        viewModelScope.launch {
            val snapshot = _uiState.value.effectiveSnapshotForBackup
            val secret = if (encrypt) passphrase else null
            val result = storageRepo.saveLocalSnapshot(snapshot, fileName, secret)
            val vaults = storageRepo.listSavedVaults()
            result.fold(
                onSuccess = { summary ->
                    _uiState.update {
                        it.copy(
                            savedVaults = vaults,
                            statusBannerMessage = "Saved ${summary.fileName} to Vaults."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusBannerMessage = "Export failed: ${err.localizedMessage}")
                    }
                }
            )
        }
    }

    fun completeExternalDownload(uri: Uri) {
        val draft = _uiState.value.exportDraft ?: ExportDraftConfig(
            fileName = storageRepo.generateDefaultFilename(),
            encrypt = false,
            passphrase = ""
        )
        viewModelScope.launch {
            val snapshot = _uiState.value.effectiveSnapshotForBackup
            val secret = if (draft.encrypt) draft.passphrase else null
            val externalRes = storageRepo.writeToExternalUri(uri, snapshot, secret)
            storageRepo.saveLocalSnapshot(snapshot, draft.fileName, secret)
            val vaults = storageRepo.listSavedVaults()

            externalRes.fold(
                onSuccess = { byteCount ->
                    _uiState.update {
                        it.copy(
                            exportDraft = null,
                            savedVaults = vaults,
                            statusBannerMessage = "Downloaded ${draft.fileName} (${byteCount} bytes) & saved local copy."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            exportDraft = null,
                            savedVaults = vaults,
                            statusBannerMessage = "Could not write file: ${err.localizedMessage}"
                        )
                    }
                }
            )
        }
    }

    fun exportExistingVaultToUri(vault: SavedVaultSummary, uri: Uri) {
        viewModelScope.launch {
            storageRepo.writeRawFileToUri(vault.filePath, uri).fold(
                onSuccess = { bytes ->
                    _uiState.update {
                        it.copy(statusBannerMessage = "Downloaded ${vault.fileName} ($bytes bytes).")
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusBannerMessage = "Download failed: ${err.localizedMessage}")
                    }
                }
            )
        }
    }

    fun importFromExternalUri(uri: Uri) {
        viewModelScope.launch {
            storageRepo.readFromExternalUri(uri).fold(
                onSuccess = { raw ->
                    val label = uri.lastPathSegment?.substringAfterLast('/') ?: "Uploaded .netvault"
                    processDecodedVault(label, raw, passphrase = null)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusBannerMessage = "Upload failed: ${err.localizedMessage}")
                    }
                }
            )
        }
    }

    fun loadSavedVaultIntoRestore(vault: SavedVaultSummary) {
        viewModelScope.launch {
            storageRepo.readLocalFile(vault.filePath).fold(
                onSuccess = { raw ->
                    processDecodedVault(vault.fileName, raw, passphrase = null)
                    _uiState.update { it.copy(currentTab = AppTab.RESTORE) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(statusBannerMessage = "Could not open ${vault.fileName}: ${err.localizedMessage}")
                    }
                }
            )
        }
    }

    fun unlockPendingVault(passphrase: String) {
        val pending = _uiState.value.pendingEncrypted ?: return
        processDecodedVault(pending.sourceLabel, pending.rawContent, passphrase = passphrase)
    }

    fun dismissPendingEncrypted() {
        _uiState.update { it.copy(pendingEncrypted = null) }
    }

    private fun processDecodedVault(sourceLabel: String, rawContent: String, passphrase: String?) {
        when (val decoded = NetVaultCodec.decode(rawContent, passphrase)) {
            is VaultDecodeResult.Success -> {
                _uiState.update {
                    it.copy(
                        currentTab = AppTab.RESTORE,
                        pendingEncrypted = null,
                        completedGuidedSteps = emptySet(),
                        loadedRestore = LoadedRestoreVault(
                            sourceLabel = sourceLabel,
                            envelope = decoded.envelope,
                            snapshot = decoded.snapshot,
                            rawPrettyJson = decoded.rawPrettyJson
                        ),
                        statusBannerMessage = "Verified $sourceLabel (SHA-256 OK). Ready to restore."
                    )
                }
            }
            is VaultDecodeResult.NeedsPassphrase -> {
                _uiState.update {
                    it.copy(
                        currentTab = AppTab.RESTORE,
                        pendingEncrypted = PendingEncryptedVault(
                            sourceLabel = sourceLabel,
                            rawContent = rawContent,
                            envelope = decoded.envelope
                        )
                    )
                }
            }
            is VaultDecodeResult.Error -> {
                _uiState.update {
                    it.copy(statusBannerMessage = decoded.message)
                }
            }
        }
    }

    fun inspectLiveSnapshotJson() {
        val (_, json) = NetVaultCodec.encode(_uiState.value.effectiveSnapshotForBackup, passphrase = null)
        _uiState.update {
            it.copy(
                rawJsonPreviewTitle = "Live .netvault Preview",
                rawJsonPreviewBody = json
            )
        }
    }

    fun inspectSavedVaultJson(vault: SavedVaultSummary) {
        viewModelScope.launch {
            storageRepo.readLocalFile(vault.filePath).onSuccess { raw ->
                _uiState.update {
                    it.copy(
                        rawJsonPreviewTitle = vault.fileName,
                        rawJsonPreviewBody = raw
                    )
                }
            }
        }
    }

    fun inspectLoadedRestoreJson() {
        val loaded = _uiState.value.loadedRestore ?: return
        _uiState.update {
            it.copy(
                rawJsonPreviewTitle = loaded.sourceLabel,
                rawJsonPreviewBody = loaded.rawPrettyJson
            )
        }
    }

    fun dismissJsonPreview() {
        _uiState.update { it.copy(rawJsonPreviewTitle = null, rawJsonPreviewBody = null) }
    }

    fun deleteSavedVault(vault: SavedVaultSummary) {
        viewModelScope.launch {
            storageRepo.deleteLocalVault(vault.filePath)
            val vaults = storageRepo.listSavedVaults()
            _uiState.update {
                it.copy(
                    savedVaults = vaults,
                    statusBannerMessage = "Deleted ${vault.fileName}."
                )
            }
        }
    }

    fun getShareIntent(vault: SavedVaultSummary): Intent {
        val uri = storageRepo.getShareableUri(vault.filePath)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "NetVault Backup: ${vault.fileName}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun prepareSystemWifiRestore(): WifiRestoreOutcome {
        val profiles = _uiState.value.loadedRestore?.snapshot?.wifiProfiles.orEmpty()
        return restoreRepo.prepareSystemWifiAddIntent(profiles)
    }

    fun applyWifiSuggestionsToSystem() {
        val profiles = _uiState.value.loadedRestore?.snapshot?.wifiProfiles.orEmpty()
        val outcome = restoreRepo.applyAppSuggestions(profiles)
        when (outcome) {
            is WifiRestoreOutcome.SuggestionsApplied -> {
                _uiState.update { it.copy(statusBannerMessage = outcome.message) }
            }
            is WifiRestoreOutcome.NeedsPassphraseOrUnsupported -> {
                _uiState.update { it.copy(statusBannerMessage = outcome.message) }
            }
            is WifiRestoreOutcome.SystemSheetIntentReady -> Unit
        }
    }

    fun applySecureSystemSettings() {
        val loaded = _uiState.value.loadedRestore ?: return
        val hasPerm = inspector.checkPermissions().hasWriteSecureSettings
        when (val result = restoreRepo.applySecureNetworkSettings(loaded.snapshot.ipAndDns, hasPerm)) {
            is SecureSettingsApplyResult.Applied -> {
                _uiState.update {
                    it.copy(
                        statusBannerMessage = result.summary,
                        adbHelperCommand = null
                    )
                }
                refreshAll()
            }
            is SecureSettingsApplyResult.PermissionRequired -> {
                _uiState.update {
                    it.copy(
                        adbHelperCommand = result.adbCommand,
                        statusBannerMessage = "Android requires WRITE_SECURE_SETTINGS (or use Guided Restore below)."
                    )
                }
            }
            is SecureSettingsApplyResult.Error -> {
                _uiState.update { it.copy(statusBannerMessage = result.message) }
            }
        }
    }

    fun dismissAdbHelper() {
        _uiState.update { it.copy(adbHelperCommand = null) }
    }

    fun toggleGuidedStepDone(stepId: String) {
        _uiState.update { state ->
            val next = state.completedGuidedSteps.toMutableSet()
            if (!next.add(stepId)) next.remove(stepId)
            state.copy(completedGuidedSteps = next)
        }
    }

    fun updateLoadedWifiPassphrase(ssid: String, passphrase: String) {
        _uiState.update { state ->
            val current = state.loadedRestore ?: return@update state
            val updatedWifi = current.snapshot.wifiProfiles.map { profile ->
                if (profile.ssid == ssid) profile.copy(passphrase = passphrase.ifBlank { null }) else profile
            }
            val updatedSnapshot = current.snapshot.copy(wifiProfiles = updatedWifi)
            state.copy(
                loadedRestore = current.copy(
                    snapshot = updatedSnapshot,
                    rawPrettyJson = NetVaultCodec.formatSnapshotJson(updatedSnapshot)
                ),
                statusBannerMessage = "Attached passphrase for \"$ssid\". Ready to save to system."
            )
        }
    }

    fun notifyMessage(message: String) {
        _uiState.update { it.copy(statusBannerMessage = message) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun getInternetPanelIntent(): Intent = restoreRepo.buildInternetPanelIntent()
    fun getWifiSettingsIntent(): Intent = restoreRepo.buildWifiSettingsIntent()
    fun getWirelessSettingsIntent(): Intent = restoreRepo.buildWirelessAndDnsSettingsIntent()
    fun getApnSettingsIntent(): Intent = restoreRepo.buildApnSettingsIntent()
    fun getVpnSettingsIntent(): Intent = restoreRepo.buildVpnSettingsIntent()
    fun getBluetoothSettingsIntent(): Intent = restoreRepo.buildBluetoothSettingsIntent()
    fun getSystemResetIntent(): Intent = restoreRepo.buildSystemResetIntent()
}
