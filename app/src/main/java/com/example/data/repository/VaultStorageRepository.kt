package com.example.data.repository

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.codec.NetVaultCodec
import com.example.data.codec.VaultDecodeResult
import com.example.data.model.NetworkSnapshot
import com.example.data.model.SavedVaultSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VaultStorageRepository(private val context: Context) {

    private val vaultDir: File
        get() = File(context.filesDir, "vaults").apply {
            if (!exists()) mkdirs()
        }

    fun generateDefaultFilename(): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(Date())
        return "NetVault_$stamp.netvault"
    }

    suspend fun saveLocalSnapshot(
        snapshot: NetworkSnapshot,
        fileName: String,
        passphrase: String?
    ): Result<SavedVaultSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeFileName(fileName)
            val (envelope, jsonContent) = NetVaultCodec.encode(snapshot, passphrase)
            val targetFile = File(vaultDir, safeName)
            targetFile.writeText(jsonContent, Charsets.UTF_8)

            SavedVaultSummary(
                fileName = safeName,
                filePath = targetFile.absolutePath,
                createdAtEpochMs = envelope.createdAtEpochMs,
                createdAtIso = envelope.createdAtIso,
                deviceLabel = "${envelope.deviceManufacturer} ${envelope.deviceModel}".trim(),
                encrypted = envelope.encrypted,
                fileSizeBytes = targetFile.length(),
                wifiCount = snapshot.wifiProfiles.size,
                bluetoothCount = snapshot.bluetoothDevices.size,
                hasPrivateDns = !snapshot.ipAndDns.privateDnsHostname.isNullOrBlank(),
                hasProxy = !snapshot.ipAndDns.httpProxyHost.isNullOrBlank()
            )
        }
    }

    suspend fun writeToExternalUri(
        uri: Uri,
        snapshot: NetworkSnapshot,
        passphrase: String?
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val (_, jsonContent) = NetVaultCodec.encode(snapshot, passphrase)
            val bytes = jsonContent.toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(bytes)
                stream.flush()
            } ?: error("Unable to open destination file stream.")
            bytes.size
        }
    }

    suspend fun writeRawFileToUri(filePath: String, uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = File(filePath).readBytes()
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(bytes)
                stream.flush()
            } ?: error("Unable to open destination file stream.")
            bytes.size
        }
    }

    suspend fun readFromExternalUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Unable to open selected .netvault file.")
        }
    }

    suspend fun readLocalFile(filePath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            File(filePath).readText(Charsets.UTF_8)
        }
    }

    suspend fun listSavedVaults(): List<SavedVaultSummary> = withContext(Dispatchers.IO) {
        val files = vaultDir.listFiles { file ->
            file.isFile && (file.name.endsWith(".netvault") || file.name.endsWith(".json"))
        }?.sortedByDescending { it.lastModified() } ?: return@withContext emptyList()

        files.mapNotNull { file ->
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return@mapNotNull null
            when (val decoded = NetVaultCodec.decode(raw, passphrase = null)) {
                is VaultDecodeResult.Success -> SavedVaultSummary(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    createdAtEpochMs = decoded.envelope.createdAtEpochMs,
                    createdAtIso = decoded.envelope.createdAtIso,
                    deviceLabel = "${decoded.envelope.deviceManufacturer} ${decoded.envelope.deviceModel}".trim(),
                    encrypted = false,
                    fileSizeBytes = file.length(),
                    wifiCount = decoded.snapshot.wifiProfiles.size,
                    bluetoothCount = decoded.snapshot.bluetoothDevices.size,
                    hasPrivateDns = !decoded.snapshot.ipAndDns.privateDnsHostname.isNullOrBlank(),
                    hasProxy = !decoded.snapshot.ipAndDns.httpProxyHost.isNullOrBlank()
                )
                is VaultDecodeResult.NeedsPassphrase -> SavedVaultSummary(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    createdAtEpochMs = decoded.envelope.createdAtEpochMs,
                    createdAtIso = decoded.envelope.createdAtIso,
                    deviceLabel = "${decoded.envelope.deviceManufacturer} ${decoded.envelope.deviceModel}".trim(),
                    encrypted = true,
                    fileSizeBytes = file.length(),
                    wifiCount = 0,
                    bluetoothCount = 0,
                    hasPrivateDns = false,
                    hasProxy = false
                )
                is VaultDecodeResult.Error -> null
            }
        }
    }

    suspend fun deleteLocalVault(filePath: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { File(filePath).delete() }.getOrDefault(false)
    }

    fun getShareableUri(filePath: String): Uri {
        val file = File(filePath)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun sanitizeFileName(input: String): String {
        val clean = input.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val base = clean.ifBlank { generateDefaultFilename() }
        return if (base.endsWith(".netvault")) base else "$base.netvault"
    }
}
