package com.example

import com.example.data.codec.Base64Provider
import com.example.data.codec.NetVaultCodec
import com.example.data.codec.VaultDecodeResult
import com.example.data.model.BluetoothDeviceRecord
import com.example.data.model.CellularRecord
import com.example.data.model.IpDnsRecord
import com.example.data.model.NetworkSnapshot
import com.example.data.model.WifiProfileRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class NetVaultCodecTest {

    private val jvmBase64 = object : Base64Provider {
        override fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        override fun decode(encoded: String): ByteArray = Base64.getDecoder().decode(encoded)
    }

    private val sampleSnapshot = NetworkSnapshot(
        capturedAtEpochMs = 1764900000000L,
        wifiProfiles = listOf(
            WifiProfileRecord(
                ssid = "HomeFiber_5G",
                securityType = "WPA2",
                passphrase = "supersecretpassword",
                isCurrentlyConnected = true
            )
        ),
        ipAndDns = IpDnsRecord(
            interfaceName = "wlan0",
            transportSummary = "Wi-Fi",
            ipv4Addresses = listOf("192.168.1.42/24"),
            dnsServers = listOf("1.1.1.1", "8.8.8.8"),
            privateDnsMode = "hostname",
            privateDnsHostname = "one.one.one.one"
        ),
        cellular = CellularRecord(
            carrierName = "SampleCarrier",
            mccMnc = "310260",
            networkType = "5G NR"
        ),
        bluetoothDevices = listOf(
            BluetoothDeviceRecord(name = "Pixel Buds", address = "AA:BB:CC:11:22:33", deviceCategory = "Audio")
        )
    )

    @Test
    fun plainEncodeAndDecodePreservesSnapshotAndChecksum() {
        val (envelope, json) = NetVaultCodec.encodeInternal(sampleSnapshot, passphrase = null, base64 = jvmBase64)
        assertFalse(envelope.encrypted)

        val decoded = NetVaultCodec.decodeInternal(json, base64 = jvmBase64)
        assertTrue(decoded is VaultDecodeResult.Success)
        val success = decoded as VaultDecodeResult.Success
        assertEquals("HomeFiber_5G", success.snapshot.wifiProfiles.first().ssid)
        assertEquals("one.one.one.one", success.snapshot.ipAndDns.privateDnsHostname)
    }

    @Test
    fun encryptedEncodeRequiresPassphraseAndDecryptsCorrectly() {
        val (envelope, json) = NetVaultCodec.encodeInternal(sampleSnapshot, passphrase = "vault-key-42", base64 = jvmBase64)
        assertTrue(envelope.encrypted)

        val needsPass = NetVaultCodec.decodeInternal(json, passphrase = null, base64 = jvmBase64)
        assertTrue(needsPass is VaultDecodeResult.NeedsPassphrase)

        val wrongPass = NetVaultCodec.decodeInternal(json, passphrase = "wrong-key", base64 = jvmBase64)
        assertTrue(wrongPass is VaultDecodeResult.Error)

        val unlocked = NetVaultCodec.decodeInternal(json, passphrase = "vault-key-42", base64 = jvmBase64)
        assertTrue(unlocked is VaultDecodeResult.Success)
        val success = unlocked as VaultDecodeResult.Success
        assertEquals("supersecretpassword", success.snapshot.wifiProfiles.first().passphrase)
    }

    @Test
    fun tamperedPlainPayloadFailsChecksumVerification() {
        val (_, json) = NetVaultCodec.encodeInternal(sampleSnapshot, passphrase = null, base64 = jvmBase64)
        val tampered = json.replace("HomeFiber_5G", "EvilTwin_5G")
        val decoded = NetVaultCodec.decodeInternal(tampered, base64 = jvmBase64)
        assertTrue(decoded is VaultDecodeResult.Error)
    }
}
