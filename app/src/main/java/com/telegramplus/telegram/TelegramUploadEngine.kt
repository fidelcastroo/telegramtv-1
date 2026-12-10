package com.telegramplus.telegram

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.telegramplus.data.local.TelegramUploadCheckpointEntity
import com.telegramplus.data.local.TelegramVfsChunkEntity
import com.telegramplus.data.local.TelegramVfsDao
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferStatus
import com.telegramplus.data.local.TransferTaskDao
import com.telegramplus.engine.NetworkMonitor
import com.telegramplus.engine.SpeedCalculator
import com.telegramplus.engine.TaskTelemetry
import com.telegramplus.engine.TechLogStore
import com.telegramplus.engine.TransferTelemetryStore
import com.telegramplus.util.Formatters
import com.telegramplus.util.StreamUtils
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@JsonClass(generateAdapter = true)
data class CompletedChunkCheckpoint(
    val partIndex: Int,
    val tdMessageId: Long,
    val tdFileId: Int,
    val remoteFileId: String,
    val partSize: Long
)

class TelegramUploadEngine(
    private val context: Context,
    private val taskDao: TransferTaskDao,
    private val vfsDao: TelegramVfsDao,
    private val vfsRepository: TelegramVfsRepository,
    private val networkMonitor: NetworkMonitor,
    private val telemetryStore: TransferTelemetryStore,
    private val logStore: TechLogStore
) {
    companion object {
        const val CHUNK_SIZE_BYTES = TelegriveProtocol.CHUNK_SIZE_BYTES // 536,870,912 (512 MiB)
        private const val COPY_BUFFER_BYTES = 512 * 1024
        private val moshi: Moshi by lazy { Moshi.Builder().build() }
        private val checkpointListAdapter by lazy {
            val type = Types.newParameterizedType(List::class.java, CompletedChunkCheckpoint::class.java)
            moshi.adapter<List<CompletedChunkCheckpoint>>(type)
        }

        private val BACKOFF_DELAYS_MS = longArrayOf(2_000L, 4_000L, 8_000L, 15_000L)

        fun retryDelayMsForAttempt(attempt: Int): Long {
            val idx = (attempt - 1).coerceIn(0, BACKOFF_DELAYS_MS.lastIndex)
            return BACKOFF_DELAYS_MS[idx]
        }

        fun buildSafeSliceFileName(vfsFileId: String, partNo: Int): String {
            val shortId = vfsFileId.replace(Regex("[^A-Za-z0-9]"), "").take(8).ifEmpty { "part" }
            return "chunk_${shortId}_%03d.part".format(partNo)
        }
    }

    private val abortFlags = ConcurrentHashMap<String, AtomicBoolean>()

    fun abortTask(taskId: String) {
        abortFlags[taskId]?.set(true)
    }

    fun abortAll() {
        abortFlags.values.forEach { it.set(true) }
    }

    suspend fun executeUpload(
        taskId: String,
        onProgressTick: () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val abortFlag = AtomicBoolean(false)
        abortFlags[taskId] = abortFlag
        val speedCalc = SpeedCalculator()
        val chunksDir = File(context.cacheDir, "tg_chunks").apply { mkdirs() }
        var currentTempSlice: File? = null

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

            val sourceUriStr = task.sourceUri
            if (sourceUriStr.isNullOrBlank()) {
                taskDao.updateStatus(taskId, TransferStatus.FAILED.name, error = "Kaynak dosya URI bulunamadı")
                return@withContext
            }
            val sourceUri = Uri.parse(sourceUriStr)

            if (!networkMonitor.isOnline) {
                taskDao.updateStatus(taskId, TransferStatus.WAITING_NETWORK.name, detail = "İnternet bağlantısı bekleniyor...")
                onProgressTick()
                networkMonitor.awaitConnectivity()
                if (abortFlag.get()) return@withContext
            }

            taskDao.updateStatus(taskId, TransferStatus.RUNNING.name, detail = "Telegrive kanalı hazırlanıyor...")
            onProgressTick()

            val channelInfo = TdLibManager.ensureTelegriveChannel()
            val channelId = channelInfo.channelId
            val vfsFileId = task.telegramFileId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val folderPath = TelegramVfsIndexSerializer.normalizeFolderPath(task.folderPath)
            val folderId = vfsRepository.resolveFolderIdByPath(folderPath)
            val folderName = vfsRepository.resolveFolderNameById(folderId)
            val totalBytes = task.totalBytes.coerceAtLeast(0L)
            val totalParts = if (totalBytes <= 0L) 1 else {
                ((totalBytes + CHUNK_SIZE_BYTES - 1L) / CHUNK_SIZE_BYTES).toInt().coerceAtLeast(1)
            }
            val isChunked = totalParts > 1 && totalBytes > CHUNK_SIZE_BYTES
            val nowMs = System.currentTimeMillis()
            val resolver = context.contentResolver

            val completedChunks = mutableListOf<CompletedChunkCheckpoint>()
            val lastDbReportMs = AtomicLong(0L)
            val lastTelemetryReportMs = AtomicLong(0L)
            var transientOnlineRetryCount = 0

            while (!abortFlag.get()) {
                val latestTask = taskDao.getById(taskId) ?: return@withContext
                if (latestTask.statusEnum == TransferStatus.PAUSED || latestTask.statusEnum == TransferStatus.CANCELLED) {
                    return@withContext
                }

                if (!networkMonitor.isOnline) {
                    taskDao.updateStatus(taskId, TransferStatus.WAITING_NETWORK.name, detail = "İnternet bağlantısı bekleniyor...")
                    onProgressTick()
                    networkMonitor.awaitConnectivity()
                    if (abortFlag.get()) return@withContext
                }

                // Restore any saved part checkpoints for pause/resume/reconnect
                completedChunks.clear()
                val existingCheckpoint = vfsDao.getCheckpoint(taskId)
                if (existingCheckpoint != null && existingCheckpoint.vfsFileId == vfsFileId) {
                    val saved = runCatching {
                        checkpointListAdapter.fromJson(existingCheckpoint.completedChunksJson).orEmpty()
                    }.getOrDefault(emptyList())
                    completedChunks.addAll(saved)
                }

                val completedBytesPrefix = completedChunks.sumOf { it.partSize }
                val startPartIndex = completedChunks.size
                if (startPartIndex >= totalParts && completedChunks.isNotEmpty()) {
                    break
                }

                var shouldRetryAfterReconnect = false
                try {
                    resolver.openInputStream(sourceUri)?.use { rawInput ->
                        if (completedBytesPrefix > 0L) {
                            StreamUtils.exactSkip(rawInput, completedBytesPrefix)
                        }

                        val copyBuffer = ByteArray(COPY_BUFFER_BYTES)
                        var cumulativeDoneBytes = completedBytesPrefix
                        val prevReportedUploadBytes = AtomicLong(0L)

                        for (partIdx in startPartIndex until totalParts) {
                            if (abortFlag.get()) return@withContext
                            val checkTask = taskDao.getById(taskId)
                            if (checkTask == null ||
                                checkTask.statusEnum == TransferStatus.PAUSED ||
                                checkTask.statusEnum == TransferStatus.CANCELLED
                            ) {
                                return@withContext
                            }

                            if (!networkMonitor.isOnline) {
                                taskDao.updateStatus(taskId, TransferStatus.WAITING_NETWORK.name, detail = "İnternet bağlantısı bekleniyor...")
                                onProgressTick()
                                networkMonitor.awaitConnectivity()
                                if (abortFlag.get()) return@withContext
                            }

                            val partNo = partIdx + 1
                            if (!chunksDir.exists()) chunksDir.mkdirs()
                            val sliceFile = File(chunksDir, buildSafeSliceFileName(vfsFileId, partNo))
                            currentTempSlice = sliceFile

                            // Stage exactly up to 512 MiB slice on disk, reusing intact slice on retry
                            val targetSliceBytes = if (totalBytes > 0L) {
                                minOf(CHUNK_SIZE_BYTES, (totalBytes - cumulativeDoneBytes).coerceAtLeast(0L))
                            } else {
                                CHUNK_SIZE_BYTES
                            }

                            val hasIntactStagedSlice = totalBytes > 0L &&
                                targetSliceBytes > 0L &&
                                sliceFile.exists() &&
                                sliceFile.length() == targetSliceBytes

                            var writtenSliceBytes = 0L
                            if (hasIntactStagedSlice) {
                                taskDao.updateStatus(
                                    taskId,
                                    TransferStatus.RUNNING.name,
                                    detail = if (totalParts > 1) {
                                        "Hazır parça $partNo/$totalParts devam ettiriliyor..."
                                    } else {
                                        "Hazır parça yüklemeye devam ediliyor..."
                                    }
                                )
                                onProgressTick()
                                StreamUtils.exactSkip(rawInput, targetSliceBytes) {
                                    abortFlag.get()
                                }
                                writtenSliceBytes = targetSliceBytes
                            } else {
                                if (sliceFile.exists()) sliceFile.delete()
                                val prepDetail = if (totalParts > 1) {
                                    "Parça $partNo/$totalParts hazırlanıyor..."
                                } else {
                                    "TDLib yüklemeye hazırlanıyor..."
                                }
                                taskDao.updateStatus(taskId, TransferStatus.RUNNING.name, detail = prepDetail)
                                onProgressTick()

                                FileOutputStream(sliceFile).use { fos ->
                                    while (writtenSliceBytes < targetSliceBytes) {
                                        if (abortFlag.get()) return@withContext
                                        val toRead = minOf(copyBuffer.size.toLong(), targetSliceBytes - writtenSliceBytes).toInt()
                                        val read = rawInput.read(copyBuffer, 0, toRead)
                                        if (read == -1) break
                                        fos.write(copyBuffer, 0, read)
                                        writtenSliceBytes += read.toLong()
                                    }
                                    fos.flush()
                                }
                            }

                            if (writtenSliceBytes == 0L && totalBytes > 0L) {
                                runCatching { sliceFile.delete() }
                                break
                            }

                            val caption = if (partNo == 1) {
                                TelegriveProtocol.buildFilePart1FormattedText(
                                    fileId = vfsFileId,
                                    fileName = task.fileName,
                                    folderId = folderId,
                                    folderName = folderName,
                                    mimeType = task.mimeType,
                                    totalSize = if (totalBytes > 0L) totalBytes else writtenSliceBytes,
                                    totalParts = totalParts,
                                    addedMs = nowMs,
                                    changedMs = nowMs,
                                    isStarred = false,
                                    isDeleted = false
                                )
                            } else {
                                TelegriveProtocol.buildFilePartNFormattedText(
                                    fileName = task.fileName,
                                    fileId = vfsFileId,
                                    partNo = partNo,
                                    totalParts = totalParts,
                                    totalSize = totalBytes
                                )
                            }

                            prevReportedUploadBytes.set(0L)
                            val sentMsg = coroutineScope {
                                val uploadScope = this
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
                                                val detail = if (totalParts > 1) {
                                                    "Parça $partNo/$totalParts yükleniyor..."
                                                } else {
                                                    "TDLib yükleniyor..."
                                                }
                                                taskDao.updateStatus(taskId, TransferStatus.RUNNING.name, detail = detail)
                                            }
                                            onProgressTick()
                                        }
                                    }
                                }
                                try {
                                    TdLibManager.sendDocumentAndWaitUpload(
                                        chatId = channelId,
                                        localFilePath = sliceFile.absolutePath,
                                        caption = caption,
                                        onUploadProgress = { uploadedInSlice, _ ->
                                            val prevBytes = prevReportedUploadBytes.getAndSet(uploadedInSlice)
                                            val delta = (uploadedInSlice - prevBytes).coerceAtLeast(0L)
                                            if (delta > 0L) {
                                                speedCalc.recordBytes(delta)
                                            }
                                            val effectiveTotal = totalBytes.coerceAtLeast(cumulativeDoneBytes + writtenSliceBytes)
                                            val currentGlobalBytes = (cumulativeDoneBytes + uploadedInSlice)
                                                .coerceAtMost(effectiveTotal)
                                            val nowElapsed = SystemClock.elapsedRealtime()

                                            val lastTel = lastTelemetryReportMs.get()
                                            if (nowElapsed - lastTel >= 250L && lastTelemetryReportMs.compareAndSet(lastTel, nowElapsed)) {
                                                val snap = speedCalc.snapshot(nowElapsed)
                                                val partLabel = if (!networkMonitor.isOnline) {
                                                    "İnternet bağlantısı bekleniyor..."
                                                } else if (totalParts > 1) {
                                                    "Parça $partNo/$totalParts • ${Formatters.formatSpeedMBps(snap.emaBytesPerSecond)}"
                                                } else {
                                                    Formatters.formatSpeedMBps(snap.emaBytesPerSecond)
                                                }
                                                telemetryStore.updateTask(
                                                    TaskTelemetry(
                                                        taskId = taskId,
                                                        direction = TransferDirection.UPLOAD,
                                                        transferredBytes = currentGlobalBytes,
                                                        totalBytes = effectiveTotal,
                                                        speedBytesPerSec = snap.bytesPerSecond,
                                                        emaSpeedBytesPerSec = snap.emaBytesPerSecond,
                                                        speedHistoryMBps = snap.historyMBps,
                                                        statusDetail = partLabel
                                                    )
                                                )
                                            }
                                            val lastDb = lastDbReportMs.get()
                                            if (nowElapsed - lastDb >= 650L && lastDbReportMs.compareAndSet(lastDb, nowElapsed)) {
                                                uploadScope.launch {
                                                    runCatching { taskDao.updateProgress(taskId, currentGlobalBytes) }
                                                    onProgressTick()
                                                }
                                            }
                                        },
                                        abortCheck = { abortFlag.get() }
                                    )
                                } finally {
                                    networkWatcherJob.cancel()
                                }
                            }

                            // UpdateMessageSendSucceeded received -> safe to delete this temporary slice now
                            runCatching { sliceFile.delete() }
                            currentTempSlice = null
                            transientOnlineRetryCount = 0

                            val sentDoc = (sentMsg.content as? TdApi.MessageDocument)?.document?.document
                            val chunkCheckpoint = CompletedChunkCheckpoint(
                                partIndex = partIdx,
                                tdMessageId = sentMsg.id,
                                tdFileId = sentDoc?.id ?: 0,
                                remoteFileId = sentDoc?.remote?.id.orEmpty(),
                                partSize = writtenSliceBytes
                            )
                            completedChunks.add(chunkCheckpoint)
                            cumulativeDoneBytes += writtenSliceBytes

                            taskDao.updateProgress(taskId, cumulativeDoneBytes)
                            val snap = speedCalc.snapshot()
                            telemetryStore.updateTask(
                                TaskTelemetry(
                                    taskId = taskId,
                                    direction = TransferDirection.UPLOAD,
                                    transferredBytes = cumulativeDoneBytes,
                                    totalBytes = totalBytes.coerceAtLeast(cumulativeDoneBytes),
                                    speedBytesPerSec = snap.bytesPerSecond,
                                    emaSpeedBytesPerSec = snap.emaBytesPerSecond,
                                    speedHistoryMBps = snap.historyMBps,
                                    statusDetail = if (totalParts > 1) "Parça $partNo/$totalParts tamamlandı" else "Tamamlandı"
                                )
                            )
                            onProgressTick()

                            vfsDao.saveCheckpoint(
                                TelegramUploadCheckpointEntity(
                                    taskId = taskId,
                                    vfsFileId = vfsFileId,
                                    channelId = channelId,
                                    currentChunkIndex = partIdx + 1,
                                    totalUploadedBytes = cumulativeDoneBytes,
                                    completedChunksJson = checkpointListAdapter.toJson(completedChunks),
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            logStore.add(
                                "TDLIB",
                                "Yüklendi: ${task.fileName} ($partNo/$totalParts, ${Formatters.formatBytes(writtenSliceBytes)}, msg=${sentMsg.id})"
                            )
                        }
                    } ?: throw IOException("Kaynak dosya akışı açılamadı: $sourceUri")
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    if (abortFlag.get()) return@withContext
                    val checkTask = runCatching { taskDao.getById(taskId) }.getOrNull()
                    if (checkTask?.statusEnum == TransferStatus.PAUSED || checkTask?.statusEnum == TransferStatus.CANCELLED) {
                        return@withContext
                    }
                    if (!networkMonitor.isOnline) {
                        transientOnlineRetryCount = 0
                        logStore.add("TDLIB", "Bağlantı kesildi; internet gelince kalınan parçadan otomatik devam edilecek: ${t.message}")
                        taskDao.updateStatus(
                            taskId,
                            TransferStatus.WAITING_NETWORK.name,
                            detail = "İnternet bağlantısı bekleniyor (parça korunuyor)..."
                        )
                        onProgressTick()
                        networkMonitor.awaitConnectivity()
                        if (!TdLibManager.isReady()) {
                            TdLibManager.awaitReadyIfConfigured(45_000L)
                        }
                        shouldRetryAfterReconnect = true
                    } else if (isRecoverableTdNetworkError(t)) {
                        transientOnlineRetryCount++
                        val waitMs = parseFloodWaitMillis(t.message) ?: retryDelayMsForAttempt(transientOnlineRetryCount)
                        logStore.add(
                            "TDLIB",
                            "Geçici TDLib/ağ kesintisi (deneme #$transientOnlineRetryCount, ${t.message}); " +
                                "${waitMs / 1000}s sonra kalınan parçadan otomatik devam edilecek"
                        )
                        taskDao.updateStatus(
                            taskId,
                            TransferStatus.RETRYING.name,
                            detail = "Otomatik yeniden deneniyor (${waitMs / 1000}s)..."
                        )
                        onProgressTick()
                        kotlinx.coroutines.delay(waitMs)
                        if (!networkMonitor.isOnline) {
                            networkMonitor.awaitConnectivity()
                        }
                        if (!TdLibManager.isReady()) {
                            TdLibManager.awaitReadyIfConfigured(45_000L)
                        }
                        shouldRetryAfterReconnect = true
                    } else {
                        throw t
                    }
                }

                if (!shouldRetryAfterReconnect) {
                    break
                }
            }

            if (abortFlag.get()) return@withContext

            val finalTotalSize = totalBytes.takeIf { it > 0L } ?: completedChunks.sumOf { it.partSize }
            val firstMsgId = completedChunks.firstOrNull { it.partIndex == 0 }?.tdMessageId ?: 0L

            val vfsEntity = TelegramVfsFileEntity(
                fileId = vfsFileId,
                fileName = task.fileName,
                totalSize = finalTotalSize,
                mimeType = task.mimeType,
                folderPath = folderPath,
                parentFolderId = folderId,
                channelId = channelId,
                isChunked = isChunked,
                chunkSize = if (isChunked) CHUNK_SIZE_BYTES else finalTotalSize,
                isFolder = false,
                isStarred = false,
                isDeleted = false,
                firstMessageId = firstMsgId,
                createdAt = nowMs,
                updatedAt = System.currentTimeMillis()
            )

            val chunkEntities = completedChunks.sortedBy { it.partIndex }.map { cp ->
                TelegramVfsChunkEntity(
                    fileId = vfsFileId,
                    partIndex = cp.partIndex,
                    messageId = (cp.tdMessageId shr 20).toInt(),
                    tdMessageId = cp.tdMessageId,
                    tdFileId = cp.tdFileId,
                    telegramFileId = cp.remoteFileId,
                    accessHash = 0L,
                    fileReferenceBase64 = "",
                    dcId = 2,
                    partSize = cp.partSize
                )
            }

            taskDao.updateStatus(taskId, TransferStatus.RUNNING.name, detail = "tgindex2 indeksi güncelleniyor...")
            onProgressTick()
            vfsRepository.saveCompletedFile(vfsEntity, chunkEntities, syncToCloud = true)
            vfsDao.deleteCheckpoint(taskId)

            taskDao.markCompleted(
                id = taskId,
                finalBytes = finalTotalSize,
                driveFileId = vfsFileId,
                localOutputUri = null,
                detail = if (isChunked) "Telegrive'a yüklendi ($totalParts parça)" else "Telegrive'a yüklendi"
            )
            onProgressTick()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val latest = runCatching { taskDao.getById(taskId) }.getOrNull()
            if (latest?.statusEnum != TransferStatus.PAUSED && latest?.statusEnum != TransferStatus.CANCELLED) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "TDLib yükleme hatası"
                logStore.add("TDLIB", "Yükleme hatası: $msg")
                taskDao.updateStatus(taskId, TransferStatus.FAILED.name, detail = msg, error = msg)
                onProgressTick()
            }
        } finally {
            val finalStatus = runCatching { taskDao.getById(taskId)?.statusEnum }.getOrNull()
            if (finalStatus == TransferStatus.COMPLETED || finalStatus == TransferStatus.CANCELLED) {
                runCatching { currentTempSlice?.delete() }
            }
            telemetryStore.removeTask(taskId)
            abortFlags.remove(taskId)
        }
    }

    private fun isRecoverableTdNetworkError(t: Throwable): Boolean {
        if (t is IOException) return true
        if (t is TdLibException && (t.code == 0 || t.code == 408 || t.code == 420 || t.code == 429 || t.code in 500..599)) {
            return true
        }
        val msg = t.message.orEmpty()
        return msg.contains("NETWORK", ignoreCase = true) ||
            msg.contains("TIMEOUT", ignoreCase = true) ||
            msg.contains("TIMED OUT", ignoreCase = true) ||
            msg.contains("CONNECTION", ignoreCase = true) ||
            msg.contains("SOCKET", ignoreCase = true) ||
            msg.contains("BROKEN PIPE", ignoreCase = true) ||
            msg.contains("CLOSED", ignoreCase = true) ||
            msg.contains("EOF", ignoreCase = true) ||
            msg.contains("RESET", ignoreCase = true) ||
            msg.contains("FLOOD_WAIT", ignoreCase = true) ||
            msg.contains("504") ||
            msg.contains("503") ||
            msg.contains("502")
    }

    private fun parseFloodWaitMillis(message: String?): Long? {
        if (message.isNullOrBlank()) return null
        val match = Regex("FLOOD_WAIT[_\\s:]*(\\d+)", RegexOption.IGNORE_CASE).find(message) ?: return null
        val sec = match.groupValues.getOrNull(1)?.toLongOrNull() ?: return null
        return sec.coerceIn(1L, 60L) * 1000L
    }
}
