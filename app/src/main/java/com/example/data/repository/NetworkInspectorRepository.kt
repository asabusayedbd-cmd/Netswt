package com.example.data.repository

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.data.model.BluetoothDeviceRecord
import com.example.data.model.CellularRecord
import com.example.data.model.IpDnsRecord
import com.example.data.model.NetworkSnapshot
import com.example.data.model.SystemNetworkFlags
import com.example.data.model.WifiProfileRecord
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

data class PermissionReadiness(
    val hasLocationForWifi: Boolean,
    val hasNearbyWifi: Boolean,
    val hasPhoneState: Boolean,
    val hasBluetoothConnect: Boolean,
    val hasWriteSecureSettings: Boolean
) {
    val allOptionalRuntimeGranted: Boolean
        get() {
            val nearbyOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) hasNearbyWifi else true
            val btOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) hasBluetoothConnect else true
            return hasLocationForWifi && nearbyOk && hasPhoneState && btOk
        }
}

class NetworkInspectorRepository(private val context: Context) {

    fun checkPermissions(): PermissionReadiness {
        val locationGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val nearbyGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val phoneGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val writeSecureGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        return PermissionReadiness(
            hasLocationForWifi = locationGranted,
            hasNearbyWifi = nearbyGranted,
            hasPhoneState = phoneGranted,
            hasBluetoothConnect = btGranted,
            hasWriteSecureSettings = writeSecureGranted
        )
    }

    fun captureLiveSnapshot(): NetworkSnapshot {
        val permissions = checkPermissions()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

        val activeNetwork = cm?.activeNetwork
        val capabilities = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProperties = activeNetwork?.let { cm.getLinkProperties(it) }

        val wifiProfiles = captureWifiProfiles(wifiManager, capabilities, permissions)
        val ipAndDns = captureIpAndDns(wifiManager, capabilities, linkProperties)
        val cellular = captureCellular(permissions)
        val systemFlags = captureSystemFlags(cm, capabilities, linkProperties)
        val bluetoothDevices = captureBluetoothDevices(permissions)
        val nearbySsids = captureNearbySsids(wifiManager, permissions)

        return NetworkSnapshot(
            capturedAtEpochMs = System.currentTimeMillis(),
            wifiProfiles = wifiProfiles,
            ipAndDns = ipAndDns,
            cellular = cellular,
            systemToggles = systemFlags,
            bluetoothDevices = bluetoothDevices,
            nearbySsids = nearbySsids
        )
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun captureWifiProfiles(
        wifiManager: WifiManager?,
        capabilities: NetworkCapabilities?,
        permissions: PermissionReadiness
    ): List<WifiProfileRecord> {
        if (wifiManager == null) return emptyList()
        val records = mutableListOf<WifiProfileRecord>()

        val transportWifiInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            capabilities?.transportInfo as? WifiInfo
        } else {
            null
        }
        val legacyWifiInfo = runCatching { wifiManager.connectionInfo }.getOrNull()
        val activeInfo = transportWifiInfo ?: legacyWifiInfo

        if (activeInfo != null && activeInfo.networkId != -1) {
            val rawSsid = activeInfo.ssid.orEmpty()
            val cleanedSsid = rawSsid.removeSurrounding("\"")
            val usableSsid = when {
                cleanedSsid.isBlank() || cleanedSsid == "<unknown ssid>" -> {
                    if (!permissions.hasLocationForWifi) "Connected Wi-Fi (Grant Location for SSID)"
                    else "Hidden or Unknown SSID"
                }
                else -> cleanedSsid
            }

            val security = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (activeInfo.currentSecurityType) {
                    WifiInfo.SECURITY_TYPE_OPEN -> "OPEN"
                    WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                    WifiInfo.SECURITY_TYPE_PSK -> "WPA2"
                    WifiInfo.SECURITY_TYPE_SAE -> "WPA3"
                    WifiInfo.SECURITY_TYPE_OWE -> "OWE"
                    WifiInfo.SECURITY_TYPE_EAP,
                    WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE,
                    WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "EAP"
                    else -> "WPA2"
                }
            } else {
                "WPA2"
            }

            val isMetered = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false

            records.add(
                WifiProfileRecord(
                    ssid = usableSsid,
                    bssid = activeInfo.bssid?.takeIf { it != "02:00:00:00:00:00" },
                    securityType = security,
                    isHidden = activeInfo.hiddenSSID,
                    isMetered = isMetered,
                    frequencyMhz = activeInfo.frequency.takeIf { it > 0 },
                    linkSpeedMbps = activeInfo.linkSpeed.takeIf { it > 0 },
                    rssiDbm = activeInfo.rssi.takeIf { it > -127 && it < 0 },
                    isCurrentlyConnected = true,
                    source = WifiProfileRecord.SOURCE_ACTIVE
                )
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { wifiManager.networkSuggestions }.getOrNull()?.forEach { suggestion ->
                val ssid = suggestion.ssid ?: return@forEach
                if (records.none { it.ssid == ssid }) {
                    val security = when {
                        suggestion.passphrase != null -> "WPA2/WPA3"
                        suggestion.isEnhancedOpen -> "OWE"
                        else -> "OPEN"
                    }
                    records.add(
                        WifiProfileRecord(
                            ssid = ssid,
                            securityType = security,
                            passphrase = suggestion.passphrase,
                            isHidden = suggestion.isHiddenSsid,
                            isMetered = suggestion.isMetered,
                            isCurrentlyConnected = false,
                            source = WifiProfileRecord.SOURCE_SUGGESTION
                        )
                    )
                }
            }
        }

        return records
    }

    @Suppress("DEPRECATION")
    private fun captureIpAndDns(
        wifiManager: WifiManager?,
        capabilities: NetworkCapabilities?,
        linkProperties: LinkProperties?
    ): IpDnsRecord {
        val transports = buildList {
            if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) add("Wi-Fi")
            if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) add("Cellular")
            if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) add("Ethernet")
            if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) add("VPN")
        }
        val transportSummary = if (transports.isEmpty()) "Disconnected" else transports.joinToString(" + ")

        val ipv4s = mutableListOf<String>()
        val ipv6s = mutableListOf<String>()
        linkProperties?.linkAddresses?.forEach { linkAddr ->
            val addr = linkAddr.address
            val formatted = "${addr.hostAddress}/${linkAddr.prefixLength}"
            when (addr) {
                is Inet4Address -> ipv4s.add(formatted)
                is Inet6Address -> ipv6s.add(formatted)
            }
        }

        val gateways = linkProperties?.routes
            ?.mapNotNull { route ->
                route.gateway?.takeIf { !it.isAnyLocalAddress }?.hostAddress
            }
            ?.distinct()
            ?: emptyList()

        val dnsServers = linkProperties?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.distinct()
            ?: emptyList()

        val dhcp = runCatching { wifiManager?.dhcpInfo }.getOrNull()
        val dhcpGateway = dhcp?.gateway?.takeIf { it != 0 }?.let { intToIpv4(it) }
        val dhcpNetmask = dhcp?.netmask?.takeIf { it != 0 }?.let { intToIpv4(it) }
        val dhcpServer = dhcp?.serverAddress?.takeIf { it != 0 }?.let { intToIpv4(it) }
        val dhcpLease = dhcp?.leaseDuration?.takeIf { it > 0 }

        val privateDnsModeGlobal = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull()

        val privateDnsHostGlobal = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull()

        val privateDnsHostLink = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProperties?.privateDnsServerName
        } else {
            null
        }

        val privateDnsActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProperties?.isPrivateDnsActive == true
        } else {
            false
        }

        val resolvedPrivateDnsMode = when {
            !privateDnsModeGlobal.isNullOrBlank() -> privateDnsModeGlobal
            privateDnsActive && !privateDnsHostLink.isNullOrBlank() -> "hostname"
            privateDnsActive -> "opportunistic"
            else -> "off"
        }

        val resolvedPrivateDnsHost = privateDnsHostGlobal?.takeIf { it.isNotBlank() }
            ?: privateDnsHostLink?.takeIf { it.isNotBlank() }

        val linkProxy = linkProperties?.httpProxy
        val globalHttpProxy = runCatching {
            Settings.Global.getString(context.contentResolver, Settings.Global.HTTP_PROXY)
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val globalProxyHost = runCatching {
            Settings.Global.getString(context.contentResolver, "global_http_proxy_host")
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val globalProxyPort = runCatching {
            Settings.Global.getInt(context.contentResolver, "global_http_proxy_port")
        }.getOrNull()?.takeIf { it > 0 }

        return IpDnsRecord(
            interfaceName = linkProperties?.interfaceName,
            transportSummary = transportSummary,
            ipv4Addresses = ipv4s,
            ipv6Addresses = ipv6s,
            gateways = gateways,
            dnsServers = dnsServers,
            dhcpGateway = dhcpGateway,
            dhcpNetmask = dhcpNetmask,
            dhcpServerAddress = dhcpServer,
            dhcpLeaseDurationSec = dhcpLease,
            privateDnsMode = resolvedPrivateDnsMode,
            privateDnsHostname = resolvedPrivateDnsHost,
            httpProxyHost = linkProxy?.host?.takeIf { it.isNotBlank() } ?: globalProxyHost,
            httpProxyPort = linkProxy?.port?.takeIf { it > 0 } ?: globalProxyPort,
            httpProxyExclusions = linkProxy?.exclusionList?.toList().orEmpty(),
            globalProxySetting = globalHttpProxy
        )
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun captureCellular(permissions: PermissionReadiness): CellularRecord {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return CellularRecord()

        val carrierName = tm.networkOperatorName?.takeIf { it.isNotBlank() }
        val simOperatorName = tm.simOperatorName?.takeIf { it.isNotBlank() }
        val mccMnc = tm.networkOperator?.takeIf { it.isNotBlank() }
            ?: tm.simOperator?.takeIf { it.isNotBlank() }

        val isDataEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && permissions.hasPhoneState) {
            runCatching { tm.isDataEnabled }.getOrNull()
        } else {
            readGlobalBool("mobile_data")
        }

        val isRoamingEnabled = readGlobalBool(Settings.Global.DATA_ROAMING)

        val networkTypeLabel = if (permissions.hasPhoneState) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { tm.dataNetworkType }.getOrElse { TelephonyManager.NETWORK_TYPE_UNKNOWN }
            } else {
                runCatching { tm.networkType }.getOrElse { TelephonyManager.NETWORK_TYPE_UNKNOWN }
            }
            mapTelephonyNetworkType(type)
        } else {
            "Requires Phone Permission"
        }

        val activeSimCount = if (permissions.hasPhoneState) {
            val subMgr = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            runCatching { subMgr?.activeSubscriptionInfoCount }.getOrNull()
        } else {
            null
        }

        return CellularRecord(
            carrierName = carrierName,
            simOperatorName = simOperatorName,
            mccMnc = mccMnc,
            networkType = networkTypeLabel,
            isDataEnabled = isDataEnabled,
            isDataRoamingEnabled = isRoamingEnabled,
            activeSimCount = activeSimCount
        )
    }

    private fun captureSystemFlags(
        cm: ConnectivityManager?,
        capabilities: NetworkCapabilities?,
        linkProperties: LinkProperties?
    ): SystemNetworkFlags {
        val vpnActive = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val vpnInterface = if (vpnActive) linkProperties?.interfaceName else null
        val isMetered = cm?.isActiveNetworkMetered

        return SystemNetworkFlags(
            wifiEnabled = readGlobalBool(Settings.Global.WIFI_ON),
            mobileDataEnabled = readGlobalBool("mobile_data"),
            bluetoothEnabled = readGlobalBool(Settings.Global.BLUETOOTH_ON),
            airplaneModeEnabled = readGlobalBool(Settings.Global.AIRPLANE_MODE_ON),
            wifiScanAlwaysEnabled = readGlobalBool("wifi_scan_always_enabled"),
            isMeteredConnection = isMetered,
            vpnActive = vpnActive,
            vpnInterface = vpnInterface
        )
    }

    @SuppressLint("MissingPermission")
    private fun captureBluetoothDevices(permissions: PermissionReadiness): List<BluetoothDeviceRecord> {
        if (!permissions.hasBluetoothConnect) return emptyList()
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter ?: return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty().map { device ->
                val category = when (device.bluetoothClass?.majorDeviceClass) {
                    BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio"
                    BluetoothClass.Device.Major.PHONE -> "Phone"
                    BluetoothClass.Device.Major.COMPUTER -> "Computer"
                    BluetoothClass.Device.Major.WEARABLE -> "Wearable"
                    BluetoothClass.Device.Major.PERIPHERAL -> "Peripheral"
                    else -> "Other"
                }
                BluetoothDeviceRecord(
                    name = device.name?.takeIf { it.isNotBlank() } ?: "Unnamed Device",
                    address = device.address.orEmpty(),
                    deviceCategory = category,
                    bondState = "Bonded"
                )
            }.sortedBy { it.name.lowercase() }
        }.getOrElse { emptyList() }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun captureNearbySsids(
        wifiManager: WifiManager?,
        permissions: PermissionReadiness
    ): List<String> {
        if (wifiManager == null || !permissions.hasLocationForWifi) return emptyList()
        return runCatching {
            wifiManager.scanResults.orEmpty()
                .mapNotNull { result ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        result.wifiSsid?.toString()?.removeSurrounding("\"")
                    } else {
                        result.SSID
                    }?.takeIf { it.isNotBlank() }
                }
                .distinct()
                .sorted()
        }.getOrElse { emptyList() }
    }

    private fun readGlobalBool(key: String): Boolean? {
        return runCatching {
            when (Settings.Global.getInt(context.contentResolver, key)) {
                1 -> true
                0 -> false
                else -> null
            }
        }.getOrNull()
    }

    private fun intToIpv4(ipInt: Int): String {
        val bytes = byteArrayOf(
            (ipInt and 0xFF).toByte(),
            (ipInt shr 8 and 0xFF).toByte(),
            (ipInt shr 16 and 0xFF).toByte(),
            (ipInt shr 24 and 0xFF).toByte()
        )
        return InetAddress.getByAddress(bytes).hostAddress.orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun mapTelephonyNetworkType(type: Int): String {
        return when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
            TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_CDMA -> "2G"
            TelephonyManager.NETWORK_TYPE_UNKNOWN -> "None / Unknown"
            else -> "Mobile ($type)"
        }
    }
}
