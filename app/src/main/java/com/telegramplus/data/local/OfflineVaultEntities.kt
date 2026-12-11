package com.telegramplus.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.telegramplus.util.MediaTypeDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

@Immutable
@Entity(tableName = "offline_vault_items")
data class OfflineVaultEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val localFilePath: String,
    val sourceCloud: String,
    val sourceFileId: String,
    val downloadedAt: Long = System.currentTimeMillis()
) {
    val isVideo: Boolean
        get() = MediaTypeDetector.isVideo(fileName = fileName, mimeType = mimeType)

    val isAudio: Boolean
        get() = MediaTypeDetector.isAudio(fileName = fileName, mimeType = mimeType)

    val isImage: Boolean
        get() = MediaTypeDetector.isImage(fileName = fileName, mimeType = mimeType)
}

/**
 * Seekable AES-128-CTR cipher utilities for .tgv encrypted offline vault files.
 * Encryption and decryption are symmetric and support arbitrary byte-offset seeks
 * without decrypting the full file into plaintext on disk.
 */
object VaultCipherHelper {
    private const val ALGORITHM = "AES/CTR/NoPadding"
    private const val BLOCK_SIZE = 16

    fun deriveInitialCounter(vaultId: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("tgv:$vaultId".toByteArray(Charsets.UTF_8))
        return digest.copyOf(BLOCK_SIZE)
    }

    fun counterForBlock(initialCounter: ByteArray, blockIndex: Long): ByteArray {
        require(initialCounter.size == BLOCK_SIZE) { "Counter must be 16 bytes" }
        val result = initialCounter.copyOf()
        var carry = blockIndex.toULong()
        var i = BLOCK_SIZE - 1
        while (i >= 0 && carry > 0uL) {
            val current = result[i].toInt() and 0xFF
            val sum = current.toULong() + (carry and 0xFFuL)
            result[i] = (sum and 0xFFuL).toByte()
            carry = (carry shr 8) + (sum shr 8)
            i--
        }
        return result
    }

    fun createCipherAtOffset(keyBytes: ByteArray, vaultId: String, fileOffset: Long): Cipher {
        require(keyBytes.size == 16) { "AES-128 key must be 16 bytes" }
        require(fileOffset >= 0L) { "fileOffset must be non-negative" }
        val blockIndex = fileOffset / BLOCK_SIZE.toLong()
        val intraOffset = (fileOffset % BLOCK_SIZE.toLong()).toInt()
        val initialCounter = deriveInitialCounter(vaultId)
        val blockCounter = counterForBlock(initialCounter, blockIndex)
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(blockCounter)
        )
        if (intraOffset > 0) {
            cipher.update(ByteArray(intraOffset))
        }
        return cipher
    }

    fun transformSliceAtOffset(
        keyBytes: ByteArray,
        vaultId: String,
        fileOffset: Long,
        input: ByteArray,
        inputOffset: Int = 0,
        length: Int = input.size - inputOffset
    ): ByteArray {
        if (length <= 0) return ByteArray(0)
        val cipher = createCipherAtOffset(keyBytes, vaultId, fileOffset)
        return cipher.update(input, inputOffset, length) ?: ByteArray(0)
    }

    fun encryptingOutputStream(
        delegate: OutputStream,
        keyBytes: ByteArray,
        vaultId: String
    ): OutputStream {
        val cipher = createCipherAtOffset(keyBytes, vaultId, 0L)
        return object : FilterOutputStream(delegate) {
            override fun write(b: Int) {
                val single = byteArrayOf(b.toByte())
                val enc = cipher.update(single) ?: return
                out.write(enc)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                if (len <= 0) return
                val enc = cipher.update(b, off, len) ?: return
                if (enc.isNotEmpty()) {
                    out.write(enc, 0, enc.size)
                }
            }

            override fun flush() {
                out.flush()
            }

            override fun close() {
                runCatching {
                    val tail = cipher.doFinal()
                    if (tail != null && tail.isNotEmpty()) {
                        out.write(tail)
                    }
                    out.flush()
                }
                out.close()
            }
        }
    }
}

@Dao
interface OfflineVaultDao {
    @Query("SELECT * FROM offline_vault_items ORDER BY downloadedAt DESC")
    fun observeAll(): Flow<List<OfflineVaultEntity>>

    @Query("SELECT * FROM offline_vault_items ORDER BY downloadedAt DESC")
    suspend fun getAll(): List<OfflineVaultEntity>

    @Query("SELECT * FROM offline_vault_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): OfflineVaultEntity?

    @Query("SELECT * FROM offline_vault_items WHERE sourceCloud = :sourceCloud AND sourceFileId = :sourceFileId LIMIT 1")
    suspend fun getBySource(sourceCloud: String, sourceFileId: String): OfflineVaultEntity?

    @Query("SELECT * FROM offline_vault_items WHERE sourceFileId IN (:sourceFileIds)")
    suspend fun getBySourceFileIds(sourceFileIds: List<String>): List<OfflineVaultEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: OfflineVaultEntity)

    @Query("DELETE FROM offline_vault_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM offline_vault_items WHERE sourceFileId IN (:sourceFileIds)")
    suspend fun deleteBySourceFileIds(sourceFileIds: List<String>)
}

class OfflineVaultManager(
    private val context: Context,
    private val dao: OfflineVaultDao
) {
    companion object {
        const val VAULT_DIR_NAME = "offline_vault"
        const val VAULT_EXTENSION = ".tgv"
        const val VAULT_URI_SCHEME = "tgvault://"
        private const val MASTER_KEY_FILE_NAME = ".tgv_master_key"
    }

    private val keyLock = Any()

    val vaultDir: File
        get() = File(context.filesDir, VAULT_DIR_NAME).apply {
            if (!exists()) mkdirs()
            val nomedia = File(this, ".nomedia")
            if (!nomedia.exists()) {
                runCatching { nomedia.createNewFile() }
            }
        }

    fun getOrCreateMasterKey(): ByteArray {
        synchronized(keyLock) {
            val keyFile = File(context.filesDir, MASTER_KEY_FILE_NAME)
            if (keyFile.exists() && keyFile.length() == 16L) {
                val existing = runCatching { keyFile.readBytes() }.getOrNull()
                if (existing != null && existing.size == 16) return existing
            }
            val generated = ByteArray(16)
            SecureRandom().nextBytes(generated)
            keyFile.parentFile?.mkdirs()
            keyFile.writeBytes(generated)
            return generated
        }
    }

    fun observeAll(): Flow<List<OfflineVaultEntity>> = dao.observeAll()

    fun allocateVaultTarget(): Pair<String, File> {
        val vaultId = UUID.randomUUID().toString()
        val vaultFile = File(vaultDir, "$vaultId$VAULT_EXTENSION")
        return vaultId to vaultFile
    }

    suspend fun getExistingVaultForTelegramFile(sourceFileId: String): OfflineVaultEntity? = withContext(Dispatchers.IO) {
        if (sourceFileId.isBlank()) return@withContext null
        val entity = dao.getBySource("TELEGRAM", sourceFileId) ?: return@withContext null
        val file = File(entity.localFilePath)
        if (file.exists() && file.length() > 0L) entity else null
    }

    suspend fun saveVaultRecord(
        vaultId: String,
        vaultFile: File,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        sourceCloud: String,
        sourceFileId: String
    ): OfflineVaultEntity = withContext(Dispatchers.IO) {
        val actualSize = sizeBytes.takeIf { it > 0L } ?: vaultFile.length().coerceAtLeast(0L)
        val entity = OfflineVaultEntity(
            id = vaultId,
            fileName = fileName,
            mimeType = mimeType.ifBlank { "application/octet-stream" },
            sizeBytes = actualSize,
            localFilePath = vaultFile.absolutePath,
            sourceCloud = sourceCloud,
            sourceFileId = sourceFileId,
            downloadedAt = System.currentTimeMillis()
        )
        dao.upsert(entity)
        entity
    }

    suspend fun deleteVaultItem(item: OfflineVaultEntity) = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(item.localFilePath)
            if (file.exists()) file.delete()
        }
        dao.deleteById(item.id)
    }

    suspend fun deleteVaultItemById(id: String) = withContext(Dispatchers.IO) {
        val item = dao.getById(id)
        if (item != null) {
            deleteVaultItem(item)
        } else {
            dao.deleteById(id)
        }
    }

    suspend fun getById(id: String): OfflineVaultEntity? = withContext(Dispatchers.IO) {
        dao.getById(id)
    }

    suspend fun deleteCachedMediaBySourceIds(sourceFileIds: List<String>): List<String> = withContext(Dispatchers.IO) {
        val cleanIds = sourceFileIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanIds.isEmpty()) return@withContext emptyList()
        val matched = dao.getBySourceFileIds(cleanIds)
        val deletedNames = mutableListOf<String>()
        matched.forEach { entity ->
            runCatching {
                val f = File(entity.localFilePath)
                if (f.exists()) f.delete()
                val partFile = File("${entity.localFilePath}.part")
                if (partFile.exists()) partFile.delete()
            }
            deletedNames.add(entity.fileName)
        }
        // Unconditionally delete all Room records matching these sourceFileIds
        dao.deleteBySourceFileIds(cleanIds)

        val episodesDir = File(context.filesDir, "offline_episodes")
        cleanIds.forEach { idKey ->
            runCatching {
                val part = File(vaultDir, "$idKey.mp4.part")
                if (part.exists()) part.delete()
                val direct = File(vaultDir, "$idKey.mp4")
                if (direct.exists()) {
                    direct.delete()
                    if (!deletedNames.contains(direct.name)) deletedNames.add(direct.name)
                }
                val epFile = File(episodesDir, "$idKey.mp4")
                if (epFile.exists()) {
                    epFile.delete()
                    if (!deletedNames.contains(epFile.name)) deletedNames.add(epFile.name)
                }
                val epPart = File(episodesDir, "$idKey.mp4.part")
                if (epPart.exists()) epPart.delete()
            }
        }
        deletedNames
    }
}
