package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import com.example.data.model.IpDnsRecord
import com.example.data.model.WifiProfileRecord

sealed interface WifiRestoreOutcome {
    data class SystemSheetIntentReady(val intent: Intent, val count: Int) : WifiRestoreOutcome
    data class SuggestionsApplied(val count: Int, val message: String) : WifiRestoreOutcome
    data class NeedsPassphraseOrUnsupported(val message: String) : WifiRestoreOutcome
}

sealed interface SecureSettingsApplyResult {
    data class Applied(val summary: String) : SecureSettingsApplyResult
    data class PermissionRequired(val adbCommand: String) : SecureSettingsApplyResult
    data class Error(val message: String) : SecureSettingsApplyResult
}

class NetworkRestoreRepository(private val context: Context) {

    fun prepareSystemWifiAddIntent(profiles: List<WifiProfileRecord>): WifiRestoreOutcome {
        val eligible = profiles.filter { profile ->
            val ssidClean = profile.ssid.trim()
            val isPlaceholder = ssidClean.startsWith("Connected Wi-Fi") || ssidClean == "Hidden or Unknown SSID"
            if (isPlaceholder || ssidClean.isBlank()) return@filter false
            when (profile.securityType.uppercase()) {
                "OPEN", "OWE" -> true
                "EAP" -> false
                else -> !profile.passphrase.isNullOrBlank()
            }
        }

        if (eligible.isEmpty()) {
            return WifiRestoreOutcome.NeedsPassphraseOrUnsupported(
                "No restorable Wi-Fi credentials found. Attach a passphrase to your saved Wi-Fi networks before restoring."
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val suggestions = ArrayList<WifiNetworkSuggestion>()
            eligible.forEach { profile ->
                buildSuggestion(profile)?.let { suggestions.add(it) }
            }
            if (suggestions.isEmpty()) {
                return WifiRestoreOutcome.NeedsPassphraseOrUnsupported(
                    "Could not construct valid Wi-Fi profiles from the selected entries."
                )
            }
            val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS).apply {
                putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, suggestions)
            }
            return WifiRestoreOutcome.SystemSheetIntentReady(intent, suggestions.size)
        }

        return applyAppSuggestions(eligible)
    }

    fun applyAppSuggestions(profiles: List<WifiProfileRecord>): WifiRestoreOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return WifiRestoreOutcome.NeedsPassphraseOrUnsupported(
                "Programmatic Wi-Fi network restoration requires Android 10 (API 29) or higher."
            )
        }

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return WifiRestoreOutcome.NeedsPassphraseOrUnsupported("Wi-Fi service unavailable on this device.")

        val suggestions = profiles.mapNotNull { buildSuggestion(it) }
        if (suggestions.isEmpty()) {
            return WifiRestoreOutcome.NeedsPassphraseOrUnsupported(
                "Add a passphrase to at least one secured Wi-Fi profile (or use an Open network) to apply."
            )
        }

        val status = wifiManager.addNetworkSuggestions(suggestions)
        return when (status) {
            WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS -> WifiRestoreOutcome.SuggestionsApplied(
                count = suggestions.size,
                message = "Registered ${suggestions.size} Wi-Fi profile(s) with Android Wi-Fi Manager."
            )
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE -> WifiRestoreOutcome.SuggestionsApplied(
                count = suggestions.size,
                message = "Wi-Fi suggestions already registered on this device."
            )
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_APP_DISALLOWED -> WifiRestoreOutcome.NeedsPassphraseOrUnsupported(
                "Android denied Wi-Fi suggestions for this app. Use 'Save Wi-Fi to System' or System Settings."
            )
            else -> WifiRestoreOutcome.NeedsPassphraseOrUnsupported(
                "Wi-Fi Manager returned status code $status."
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun buildSuggestion(profile: WifiProfileRecord): WifiNetworkSuggestion? {
        val ssid = profile.ssid.trim()
        if (ssid.isBlank() || ssid.startsWith("Connected Wi-Fi")) return null

        val builder = WifiNetworkSuggestion.Builder()
            .setSsid(ssid)
            .setIsHiddenSsid(profile.isHidden)
            .setIsMetered(profile.isMetered)

        when (profile.securityType.uppercase()) {
            "OPEN" -> Unit
            "OWE" -> builder.setIsEnhancedOpen(true)
            "WPA3" -> {
                val pass = profile.passphrase?.takeIf { it.length >= 8 } ?: return null
                builder.setWpa3Passphrase(pass)
            }
            "WPA2", "WPA2/WPA3", "PSK", "UNKNOWN" -> {
                val pass = profile.passphrase?.takeIf { it.length >= 8 } ?: return null
                builder.setWpa2Passphrase(pass)
            }
            else -> return null
        }

        return runCatching { builder.build() }.getOrNull()
    }

    fun applySecureNetworkSettings(ipAndDns: IpDnsRecord, hasWriteSecureSettings: Boolean): SecureSettingsApplyResult {
        if (!hasWriteSecureSettings) {
            return SecureSettingsApplyResult.PermissionRequired(
                adbCommand = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"
            )
        }

        return try {
            val appliedItems = mutableListOf<String>()
            val mode = ipAndDns.privateDnsMode.lowercase()
            if (mode in listOf("off", "opportunistic", "hostname")) {
                Settings.Global.putString(context.contentResolver, "private_dns_mode", mode)
                if (mode == "hostname" && !ipAndDns.privateDnsHostname.isNullOrBlank()) {
                    Settings.Global.putString(
                        context.contentResolver,
                        "private_dns_specifier",
                        ipAndDns.privateDnsHostname
                    )
                    appliedItems.add("Private DNS (${ipAndDns.privateDnsHostname})")
                } else {
                    appliedItems.add("Private DNS ($mode)")
                }
            }

            if (!ipAndDns.httpProxyHost.isNullOrBlank() && ipAndDns.httpProxyPort != null) {
                val proxyString = "${ipAndDns.httpProxyHost}:${ipAndDns.httpProxyPort}"
                Settings.Global.putString(context.contentResolver, Settings.Global.HTTP_PROXY, proxyString)
                appliedItems.add("HTTP Proxy ($proxyString)")
            }

            if (appliedItems.isEmpty()) {
                SecureSettingsApplyResult.Applied("No Private DNS or Global Proxy changes needed.")
            } else {
                SecureSettingsApplyResult.Applied("Applied directly to system: ${appliedItems.joinToString(", ")}")
            }
        } catch (e: SecurityException) {
            SecureSettingsApplyResult.PermissionRequired(
                adbCommand = "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"
            )
        } catch (e: Exception) {
            SecureSettingsApplyResult.Error(e.localizedMessage ?: "Failed writing system settings.")
        }
    }

    fun buildInternetPanelIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        }
    }

    fun buildWifiSettingsIntent(): Intent = Intent(Settings.ACTION_WIFI_SETTINGS)

    fun buildWirelessAndDnsSettingsIntent(): Intent = Intent(Settings.ACTION_WIRELESS_SETTINGS)

    fun buildApnSettingsIntent(): Intent {
        val apnIntent = Intent(Settings.ACTION_APN_SETTINGS)
        return if (apnIntent.resolveActivity(context.packageManager) != null) {
            apnIntent
        } else {
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).takeIf {
                it.resolveActivity(context.packageManager) != null
            } ?: Intent(Settings.ACTION_WIRELESS_SETTINGS)
        }
    }

    fun buildVpnSettingsIntent(): Intent = Intent(Settings.ACTION_VPN_SETTINGS)

    fun buildBluetoothSettingsIntent(): Intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)

    fun buildSystemResetIntent(): Intent {
        val privacyIntent = Intent(Settings.ACTION_PRIVACY_SETTINGS)
        return if (privacyIntent.resolveActivity(context.packageManager) != null) {
            privacyIntent
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }
    }
}
