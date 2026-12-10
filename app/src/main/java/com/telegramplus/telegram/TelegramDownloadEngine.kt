package com.telegramplus.telegram

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.telegramplus.data.local.OfflineVaultManager
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferStatus
import com.telegramplus.data.local.TransferTaskDao
import com.telegramplus.data.local.VaultCipherHelper
import com.telegramplus.engine.NetworkMonitor
import com.telegramplus.engine.SpeedCalculator
import com.telegramplus.engine.TaskTelemetry
import com.telegramplus.engine.TechLogStore
import com.telegramplus.engine.TransferTelemetryStore
import com.telegramplus.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class TelegramDownloadEngine(
    @Suppress("unused") private val context: Context,
    private val taskDao: TransferTaskDao,
    private val vfsRepository: TelegramVfsRepository,
    private val offlineVaultManager: OfflineVaultManager,
    private val networkMonitor: NetworkMonitor,
    private val telemetryStore: TransferTelemetryStore,
    private val logStore: TechLogStore
) {
    companion object {
        private const val COPY_BUFFER_BYTES = 512 * 1024
    }

    private val abortFlags = ConcurrentHashMap<String, AtomicBoolean>()

    fun abortTask(taskId: String) {
        abortFlags[taskId]?.set(true)
    }

    fun abortAll() {
        abortFlags.values.forEach { it.set(true) }
    }

    suspend fun executeDownload(
        taskId: String,
        onProgressTick: () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val abortFlag = AtomicBoolean(false)
        abortFlags[taskId] = abortFlag
        val speedCalc = SpeedCalculator()

        var vaultOutFile: File? = null
        var completedOk = false

        try {
            val task = taskDao.getById(taskId) ?: return@withContext
            if (task.statusEnum == TransferStatus.PAUSED || task.statusEnum == TransferStatus.CANCELLED) {
                return@withContext
            }

            if (!TdLibManager.awaitReadyIfConfigured()) {
                val msg = "Telegram TDLib oturumu hazır değil. Ayarlar'dan oturum açın."
                taskDao.updateStatus(taskId, TransferStatus.FAILED.name, detail = msg, error = msg)
                onProgressTick()
                return@withContext
            }

            val vfsFileId = task.telegramFileId?.takeIf { it.isNotBlank() } ?: task.driveFileId
            if (vfsFileId.isNullOrBlank()) {
                taskDao.updateStatus(taskId, TransferStatus.FAILED.name, error = "Telegram dosya kimliği bulunamadı")
                return@withContext
            }

            // Skip re-download if already stored in encrypted .tgv vault
            val existingVault = offlineVaultManager.getExistingVaultForTelegramFile(vfsFileId)
            if (existingVault != null) {
                taskDao.markCompleted(
                    id = taskId,
                    finalBytes = existingVault.sizeBytes,
                    driveFileId = vfsFileId,
                    localOutputUri = "${OfflineVaultManager.VAULT_URI_SCHEME}${existingVault.id}",
                    detail = "Uygulama içi şifreli kasada mevcut (.tgv)"
                )
                onProgressTick()
                completedOk = true
                return@withContext
            }

            val pair = vfsRepository.getFileWithChunks(vfsFileId)
            if (pair == null || pair.second.isEmpty()) {
                val msg = "Dosya parçaları Room indeksinde bulunamadı; indeks eşitleyin."
                taskDao.updateStatus(taskId, TransferStatus.FAILED.name, detail = msg, error = msg)
                onProgressTick()
                return@withContext
            }

            val vfsFile = pair.first
            val chunks = pair.second.sortedBy { it.partIndex }
            val totalParts = chunks.size
            val totalBytes = vfsFile.totalSize.takeIf { it > 0L }
                ?: chunks.sumOf { it.partSize }.coerceAtLeast(task.totalBytes)

            if (!networkMonitor.isOnline) {
                taskDao.updateStatus(taskId, TransferStatus.WAITING_NETWORK.name, detail = "İnternet bağlantısı bekleniyor...")
                onProgressTick()
                networkMonitor.awaitConnectivity()
                if (abortFlag.get()) return@withContext
            }

            taskDao.updateStatus(
                taskId,
                TransferStatus.RUNNING.name,
                detail = "Şifreli Çevrimdışı Kasa (.tgv) hazırlanıyor..."
            )
            onProgressTick()

            val targetHandle = openEncryptedVaultTarget()
            vaultOutFile = targetHandle.vaultFile

            var completedPrevPartsBytes = 0L
            var lastTelemetryMs = 0L
            var lastNotifyMs = 0L
            val copyBuffer = ByteArray(COPY_BUFFER_BYTES)

            targetHandle.outputStream.use { outStream ->
                for ((idx, chunk) in chunks.withIndex()) {
                    val partNo = idx + 1
                    while (!abortFlag.get()) {
                        val latest = taskDao.getById(taskId)
                        if (latest == null ||
                            latest.statusEnum == TransferStatus.PAUSED ||
                            latest.statusEnum == TransferStatus.CANCELLED
                        ) {
                            throw CancellationException("İndirme duraklatıldı/iptal edildi")
                        }

                        if (!networkMonitor.isOnline) {
                            taskDao.updateStatus(
                                taskId,
                                TransferStatus.WAITING_NETWORK.name,
                                detail = "İnternet bağlantısı bekleniyor..."
                            )
                            onProgressTick()
                            networkMonitor.awaitConnectivity()
                            if (abortFlag.get()) throw CancellationException("İndirme durduruldu")
                        }

                        taskDao.updateStatus(
                            taskId,
                            TransferStatus.RUNNING.name,
                            detail = if (totalParts > 1) "Şifreleniyor ($partNo/$totalParts)..." else "Şifreli kasaya indiriliyor..."
                        )
                        onProgressTick()

                        try {
                            val resolvedTdFile = TdLibManager.resolveDocumentFile(
                                chatId = vfsFile.channelId,
                                tdMessageId = chunk.tdMessageId,
                                remoteFileId = chunk.telegramFileId,
                                cachedTdFileId = chunk.tdFileId
                            )
                            if (resolvedTdFile.id != chunk.tdFileId && chunk.rowId > 0L) {
                                vfsRepository.updateChunkTdFileId(chunk.rowId, resolvedTdFile.id)
                            }

                            var prevReportedPartBytes = 0L
                            val downloadedFile = coroutineScope {
                                var prevOnline = networkMonitor.isOnline
                                val networkWatcherJob = launch {
                                    networkMonitor.status.collect { net ->
                                        if (net.isConnected != prevOnline) {
                                            prevOnline = net.isConnected
                                            if (!net.isConnected) {
                                                taskDao.updateStatus(
                                                    taskId,
                                                    TransferStatus.WAITING_NETWORK.name,
                                                    detail = "İnternet bağlantısı bekleniyor..."
                                                )
                                            } else {
                                                taskDao.updateStatus(
                                                    taskId,
                                                    TransferStatus.RUNNING.name,
                                                    detail = if (totalParts > 1) "Şifreleniyor ($partNo/$totalParts)..." else "Şifreli kasaya indiriliyor..."
                                                )
                                            }
                                            onProgressTick()
                                        }
                                    }
                                }
                                try {
                                    TdLibManager.downloadWholeFile(
                                        fileId = resolvedTdFile.id,
                                        priority = 24,
                                        onProgress = { downloadedInPart, expectedInPart ->
                                            val delta = (downloadedInPart - prevReportedPartBytes).coerceAtLeast(0L)
                                            if (delta > 0L) {
                                                speedCalc.recordBytes(delta)
                                                prevReportedPartBytes = downloadedInPart
                                            }
                                            val globalDone = (completedPrevPartsBytes + downloadedInPart)
                                                .coerceAtMost(totalBytes.coerceAtLeast(1L))
                                            val nowElapsed = SystemClock.elapsedRealtime()
                                            if (nowElapsed - lastTelemetryMs >= 250L) {
                                                lastTelemetryMs = nowElapsed
                                                val snap = speedCalc.snapshot(nowElapsed)
                                                val detail = if (!networkMonitor.isOnline) {
                                                    "İnternet bağlantısı bekleniyor..."
                                                } else if (totalParts > 1) {
                                                    "Parça $partNo/$totalParts • ${Formatters.formatSpeedMBps(snap.emaBytesPerSecond)}"
                                                } else {
                                                    Formatters.formatSpeedMBps(snap.emaBytesPerSecond)
                                                }
                                                telemetryStore.updateTask(
                                                    TaskTelemetry(
                                                        taskId = taskId,
                                                        direction = TransferDirection.DOWNLOAD,
                                                        transferredBytes = globalDone,
                                                        totalBytes = totalBytes.coerceAtLeast(expectedInPart),
                                                        speedBytesPerSec = snap.bytesPerSecond,
                                                        emaSpeedBytesPerSec = snap.emaBytesPerSecond,
                                                        speedHistoryMBps = snap.historyMBps,
                                                        statusDetail = detail
                                                    )
                                                )
                                            }
                                            if (nowElapsed - lastNotifyMs >= 650L) {
                                                lastNotifyMs = nowElapsed
                                                onProgressTick()
                                            }
                                        },
                                        abortCheck = { abortFlag.get() }
                                    )
                                } finally {
                                    networkWatcherJob.cancel()
                                }
                            }

                            val localPath = downloadedFile.local?.path
                            if (localPath.isNullOrBlank() || !File(localPath).exists()) {
                                throw IOException("TDLib indirilen parça dosyası bulunamadı (part=$partNo)")
                            }

                            // Encrypt and append downloaded slice into private .tgv vault
                            var partBytesWritten = 0L
                            FileInputStream(File(localPath)).use { fis ->
                                while (true) {
                                    if (abortFlag.get()) throw CancellationException("İndirme durduruldu")
                                    val read = fis.read(copyBuffer)
                                    if (read == -1) break
                                    outStream.write(copyBuffer, 0, read)
                                    partBytesWritten += read.toLong()
                                }
                            }
                            outStream.flush()

                            completedPrevPartsBytes += partBytesWritten
                            taskDao.updateProgress(taskId, completedPrevPartsBytes)
                            onProgressTick()

                            // Always reclaim TDLib cache after copying into encrypted private .tgv vault
                            TdLibManager.deleteLocalFileCache(downloadedFile.id)

                            logStore.add(
                                "VAULT",
                                "Şifrelendi (.tgv): ${vfsFile.fileName} ($partNo/$totalParts, ${Formatters.formatBytes(partBytesWritten)})"
                            )
                            break
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            if (abortFlag.get()) throw CancellationException("İndirme durduruldu")
                            if (!networkMonitor.isOnline || t is IOException) {
                                logStore.add("TDLIB", "İndirme ağ kesintisi, bağlantı bekleniyor: ${t.message}")
                                taskDao.updateStatus(
                                    taskId,
                                    TransferStatus.WAITING_NETWORK.name,
                                    detail = "İnternet bağlantısı bekleniyor..."
                                )
                                onProgressTick()
                                networkMonitor.awaitConnectivity()
                            } else {
                                throw t
                            }
                        }
                    }
                    if (abortFlag.get()) throw CancellationException("İndirme durduruldu")
                }
            }

            val finalSize = completedPrevPartsBytes.coerceAtLeast(totalBytes)
            offlineVaultManager.saveVaultRecord(
                vaultId = targetHandle.vaultId,
                vaultFile = targetHandle.vaultFile,
                fileName = vfsFile.fileName,
                mimeType = vfsFile.mimeType,
                sizeBytes = finalSize,
                sourceCloud = "TELEGRAM",
                sourceFileId = vfsFile.fileId
            )
            completedOk = true

            val finalUriString = targetHandle.resultUri.toString()
            taskDao.markCompleted(
                id = taskId,
                finalBytes = finalSize,
                driveFileId = vfsFile.fileId,
                localOutputUri = finalUriString,
                detail = "Uygulama içi şifreli Çevrimdışı Kasaya (.tgv) kaydedildi"
            )
            onProgressTick()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val latest = runCatching { taskDao.getById(taskId) }.getOrNull()
            if (latest?.statusEnum != TransferStatus.PAUSED && latest?.statusEnum != TransferStatus.CANCELLED) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "TDLib indirme hatası"
                logStore.add("TDLIB", "İndirme hatası: $msg")
                taskDao.updateStatus(taskId, TransferStatus.FAILED.name, detail = msg, error = msg)
                onProgressTick()
            }
        } finally {
            if (!completedOk) {
                vaultOutFile?.let { file ->
                    runCatching { if (file.exists()) file.delete() }
                }
            }
            telemetryStore.removeTask(taskId)
            abortFlags.remove(taskId)
        }
    }

    private data class EncryptedVaultHandle(
        val outputStream: OutputStream,
        val vaultFile: File,
        val resultUri: Uri,
        val vaultId: String
    )

    private fun openEncryptedVaultTarget(): EncryptedVaultHandle {
        val keyBytes = offlineVaultManager.getOrCreateMasterKey()
        val (vaultId, vaultFile) = offlineVaultManager.allocateVaultTarget()
        val bufferedOut = BufferedOutputStream(FileOutputStream(vaultFile), COPY_BUFFER_BYTES)
        val cipherOut = VaultCipherHelper.encryptingOutputStream(bufferedOut, keyBytes, vaultId)
        return EncryptedVaultHandle(
            outputStream = cipherOut,
            vaultFile = vaultFile,
            resultUri = Uri.parse("${OfflineVaultManager.VAULT_URI_SCHEME}$vaultId"),
            vaultId = vaultId
        )
    }
}
