package com.example.data.model

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class NetVaultEnvelope(
    val magic: String = MAGIC_HEADER,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtIso: String,
    val createdAtEpochMs: Long,
    val deviceManufacturer: String,
    val deviceModel: String,
    val androidVersion: String,
    val apiLevel: Int,
    val encrypted: Boolean,
    val saltBase64: String? = null,
    val ivBase64: String? = null,
    val encryptedPayloadBase64: String? = null,
    val sha256Checksum: String,
    val payload: NetworkSnapshot? = null
) {
    companion object {
        const val MAGIC_HEADER = "NETVAULT_V1"
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

@JsonClass(generateAdapter = true)
data class NetworkSnapshot(
    val capturedAtEpochMs: Long,
    val wifiProfiles: List<WifiProfileRecord> = emptyList(),
    val ipAndDns: IpDnsRecord = IpDnsRecord(),
    val cellular: CellularRecord = CellularRecord(),
    val systemToggles: SystemNetworkFlags = SystemNetworkFlags(),
    val bluetoothDevices: List<BluetoothDeviceRecord> = emptyList(),
    val nearbySsids: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WifiProfileRecord(
    val ssid: String,
    val bssid: String? = null,
    val securityType: String = "WPA2",
    val passphrase: String? = null,
    val isHidden: Boolean = false,
    val isMetered: Boolean = false,
    val frequencyMhz: Int? = null,
    val linkSpeedMbps: Int? = null,
    val rssiDbm: Int? = null,
    val isCurrentlyConnected: Boolean = false,
    val source: String = SOURCE_ACTIVE
) {
    companion object {
        const val SOURCE_ACTIVE = "ACTIVE_CONNECTION"
        const val SOURCE_SUGGESTION = "SYSTEM_SUGGESTION"
        const val SOURCE_USER = "USER_ADDED"
    }
}

@JsonClass(generateAdapter = true)
data class IpDnsRecord(
    val interfaceName: String? = null,
    val transportSummary: String = "None",
    val ipv4Addresses: List<String> = emptyList(),
    val ipv6Addresses: List<String> = emptyList(),
    val gateways: List<String> = emptyList(),
    val dnsServers: List<String> = emptyList(),
    val dhcpGateway: String? = null,
    val dhcpNetmask: String? = null,
    val dhcpServerAddress: String? = null,
    val dhcpLeaseDurationSec: Int? = null,
    val privateDnsMode: String = "unknown",
    val privateDnsHostname: String? = null,
    val httpProxyHost: String? = null,
    val httpProxyPort: Int? = null,
    val httpProxyExclusions: List<String> = emptyList(),
    val globalProxySetting: String? = null
)

@JsonClass(generateAdapter = true)
data class CellularRecord(
    val carrierName: String? = null,
    val simOperatorName: String? = null,
    val mccMnc: String? = null,
    val networkType: String = "Unknown",
    val isDataEnabled: Boolean? = null,
    val isDataRoamingEnabled: Boolean? = null,
    val activeSimCount: Int? = null,
    val customApnEntries: List<ApnBackupNote> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ApnBackupNote(
    val name: String,
    val apn: String,
    val proxy: String? = null,
    val port: String? = null,
    val mcc: String? = null,
    val mnc: String? = null,
    val apnType: String? = null
)

@JsonClass(generateAdapter = true)
data class SystemNetworkFlags(
    val wifiEnabled: Boolean? = null,
    val mobileDataEnabled: Boolean? = null,
    val bluetoothEnabled: Boolean? = null,
    val airplaneModeEnabled: Boolean? = null,
    val wifiScanAlwaysEnabled: Boolean? = null,
    val isMeteredConnection: Boolean? = null,
    val vpnActive: Boolean = false,
    val vpnInterface: String? = null
)

@JsonClass(generateAdapter = true)
data class BluetoothDeviceRecord(
    val name: String,
    val address: String,
    val deviceCategory: String = "Other",
    val bondState: String = "Bonded"
)

@JsonClass(generateAdapter = true)
data class SavedVaultSummary(
    val fileName: String,
    val filePath: String,
    val createdAtEpochMs: Long,
    val createdAtIso: String,
    val deviceLabel: String,
    val encrypted: Boolean,
    val fileSizeBytes: Long,
    val wifiCount: Int,
    val bluetoothCount: Int,
    val hasPrivateDns: Boolean,
    val hasProxy: Boolean
)
