package com.example.data.codec

import android.os.Build
import android.util.Base64
import com.example.data.model.NetVaultEnvelope
import com.example.data.model.NetworkSnapshot
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

sealed interface VaultDecodeResult {
    data class Success(
        val envelope: NetVaultEnvelope,
        val snapshot: NetworkSnapshot,
        val rawPrettyJson: String
    ) : VaultDecodeResult

    data class NeedsPassphrase(
        val envelope: NetVaultEnvelope,
        val rawPrettyJson: String
    ) : VaultDecodeResult

    data class Error(val message: String) : VaultDecodeResult
}

internal interface Base64Provider {
    fun encode(bytes: ByteArray): String
    fun decode(encoded: String): ByteArray
}

private object AndroidBase64Provider : Base64Provider {
    override fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    override fun decode(encoded: String): ByteArray = Base64.decode(encoded, Base64.DEFAULT)
}

object NetVaultCodec {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val envelopeAdapter = moshi.adapter(NetVaultEnvelope::class.java).indent("  ")
    private val snapshotAdapter = moshi.adapter(NetworkSnapshot::class.java).indent("  ")
    private val canonicalSnapshotAdapter = moshi.adapter(NetworkSnapshot::class.java)

    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_BITS = 128

    fun encode(
        snapshot: NetworkSnapshot,
        passphrase: String? = null
    ): Pair<NetVaultEnvelope, String> = encodeInternal(snapshot, passphrase, AndroidBase64Provider)

    internal fun encodeInternal(
        snapshot: NetworkSnapshot,
        passphrase: String? = null,
        base64: Base64Provider = AndroidBase64Provider
    ): Pair<NetVaultEnvelope, String> {
        val nowMs = System.currentTimeMillis()
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val createdIso = isoFormatter.format(Date(nowMs))
        val canonicalJson = canonicalSnapshotAdapter.toJson(snapshot)
        val checksum = sha256Hex(canonicalJson.toByteArray(StandardCharsets.UTF_8))

        val trimmedPass = passphrase?.takeIf { it.isNotEmpty() }
        val envelope = if (trimmedPass == null) {
            NetVaultEnvelope(
                createdAtIso = createdIso,
                createdAtEpochMs = nowMs,
                deviceManufacturer = Build.MANUFACTURER ?: "Android",
                deviceModel = Build.MODEL ?: "Device",
                androidVersion = Build.VERSION.RELEASE ?: "",
                apiLevel = Build.VERSION.SDK_INT,
                encrypted = false,
                sha256Checksum = checksum,
                payload = snapshot
            )
        } else {
            val random = SecureRandom()
            val salt = ByteArray(16).also { random.nextBytes(it) }
            val iv = ByteArray(12).also { random.nextBytes(it) }
            val secretKey = deriveAesKey(trimmedPass, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val encryptedBytes = cipher.doFinal(canonicalJson.toByteArray(StandardCharsets.UTF_8))

            NetVaultEnvelope(
                createdAtIso = createdIso,
                createdAtEpochMs = nowMs,
                deviceManufacturer = Build.MANUFACTURER ?: "Android",
                deviceModel = Build.MODEL ?: "Device",
                androidVersion = Build.VERSION.RELEASE ?: "",
                apiLevel = Build.VERSION.SDK_INT,
                encrypted = true,
                saltBase64 = base64.encode(salt),
                ivBase64 = base64.encode(iv),
                encryptedPayloadBase64 = base64.encode(encryptedBytes),
                sha256Checksum = checksum,
                payload = null
            )
        }

        return envelope to envelopeAdapter.toJson(envelope)
    }

    fun decode(rawContent: String, passphrase: String? = null): VaultDecodeResult =
        decodeInternal(rawContent, passphrase, AndroidBase64Provider)

    internal fun decodeInternal(
        rawContent: String,
        passphrase: String? = null,
        base64: Base64Provider = AndroidBase64Provider
    ): VaultDecodeResult {
        val envelope = try {
            envelopeAdapter.fromJson(rawContent)
        } catch (e: Exception) {
            return VaultDecodeResult.Error("Invalid .netvault file format: ${e.localizedMessage ?: "Malformed JSON"}")
        } ?: return VaultDecodeResult.Error("Empty or unreadable .netvault file.")

        if (envelope.magic != NetVaultEnvelope.MAGIC_HEADER) {
            return VaultDecodeResult.Error("Unrecognized file header (${envelope.magic}). Expected ${NetVaultEnvelope.MAGIC_HEADER}.")
        }

        val prettyRaw = envelopeAdapter.toJson(envelope)

        if (!envelope.encrypted) {
            val payload = envelope.payload
                ?: return VaultDecodeResult.Error("Backup file payload is missing.")
            val computed = sha256Hex(canonicalSnapshotAdapter.toJson(payload).toByteArray(StandardCharsets.UTF_8))
            if (!computed.equals(envelope.sha256Checksum, ignoreCase = true)) {
                return VaultDecodeResult.Error("Checksum verification failed. The file may be corrupted or modified.")
            }
            return VaultDecodeResult.Success(envelope, payload, prettyRaw)
        }

        if (passphrase.isNullOrEmpty()) {
            return VaultDecodeResult.NeedsPassphrase(envelope, prettyRaw)
        }

        return try {
            val salt = base64.decode(envelope.saltBase64 ?: "")
            val iv = base64.decode(envelope.ivBase64 ?: "")
            val cipherBytes = base64.decode(envelope.encryptedPayloadBase64 ?: "")
            val secretKey = deriveAesKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val decryptedBytes = cipher.doFinal(cipherBytes)
            val decryptedJson = String(decryptedBytes, StandardCharsets.UTF_8)
            val computed = sha256Hex(decryptedBytes)
            if (!computed.equals(envelope.sha256Checksum, ignoreCase = true)) {
                return VaultDecodeResult.Error("Decrypted payload checksum mismatch.")
            }
            val payload = canonicalSnapshotAdapter.fromJson(decryptedJson)
                ?: return VaultDecodeResult.Error("Decrypted network payload could not be parsed.")
            val formattedUnlocked = snapshotAdapter.toJson(payload)
            VaultDecodeResult.Success(envelope, payload, formattedUnlocked)
        } catch (e: Exception) {
            VaultDecodeResult.Error("Incorrect passphrase or corrupted encrypted vault.")
        }
    }

    fun formatSnapshotJson(snapshot: NetworkSnapshot): String = snapshotAdapter.toJson(snapshot)

    private fun deriveAesKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
