package com.telegramplus.proxy

import android.os.SystemClock
import com.telegramplus.data.local.TelegramVfsChunkEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.VaultCipherHelper
import com.telegramplus.engine.TechLogStore
import com.telegramplus.telegram.TdLibManager
import com.telegramplus.telegram.TelegramRangeMapper
import com.telegramplus.telegram.TelegramVfsRepository
import com.telegramplus.telegram.TelegriveProtocol
import com.telegramplus.util.MimeTypeResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class ProxyStreamTarget(
    val fileId: String,
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val localVaultPath: String? = null,
    val vaultId: String? = null,
    val vaultKeyBytes: ByteArray? = null
)

data class ParsedByteRange(
    val start: Long,
    val end: Long,
    val isPartial: Boolean
)

/**
 * Lightweight loopback-only HTTP/1.1 streaming proxy bound strictly to 127.0.0.1.
 * Translates ExoPlayer & external player (VLC, MX Player, Nova) GET/HEAD + Range requests
 * into TDLib / multi-chunk Telegrive file slices or encrypted local .tgv vault files.
 */
class LocalStreamProxyServer(
    private val logStore: TechLogStore,
    private val telegramVfsRepository: TelegramVfsRepository? = null
) {
    companion object {
        private const val STREAM_BUFFER_BYTES = 128 * 1024
        private const val READ_AHEAD_BLOCK_BYTES = 512L * 1024L
        private const val HEAD_TAIL_PREFETCH_BYTES = 1024L * 1024L
        private const val TDLIB_READY_SLICE_BYTES = 128L * 1024L
        private const val TDLIB_PREFETCH_WINDOW_BYTES = 8L * 1024L * 1024L
        private const val STREAM_TIMEOUT_MS = 40_000L
        private const val MAX_HEADER_LINES = 64
        private const val MAX_RING_BLOCKS = 24
        private const val MAX_PINNED_HEAD_TAIL_FILES = 6

        fun parseByteRange(rangeHeader: String?, totalSize: Long): ParsedByteRange? {
            if (rangeHeader.isNullOrBlank()) {
                return ParsedByteRange(0L, (totalSize - 1L).coerceAtLeast(0L), isPartial = false)
            }
            val cleaned = rangeHeader.trim()
            if (!cleaned.startsWith("bytes=", ignoreCase = true)) return null
            val spec = cleaned.substring(6).substringBefore(',').trim()
            val dashIdx = spec.indexOf('-')
            if (dashIdx < 0) return null

            val startStr = spec.substring(0, dashIdx).trim()
            val endStr = spec.substring(dashIdx + 1).trim()

            return if (startStr.isEmpty()) {
                val suffix = endStr.toLongOrNull() ?: return null
                if (suffix <= 0L || totalSize <= 0L) return null
                val start = (totalSize - suffix).coerceAtLeast(0L)
                ParsedByteRange(start, totalSize - 1L, isPartial = true)
            } else {
                val start = startStr.toLongOrNull() ?: return null
                if (start < 0L || (totalSize > 0L && start >= totalSize)) return null
                val rawEnd = if (endStr.isEmpty()) {
                    totalSize - 1L
                } else {
                    endStr.toLongOrNull() ?: return null
                }
                val clampedEnd = if (totalSize > 0L) minOf(rawEnd, totalSize - 1L) else rawEnd
                if (clampedEnd < start) return null
                ParsedByteRange(start, clampedEnd, isPartial = true)
            }
        }

        private fun generateSessionToken(): String {
            val bytes = ByteArray(16)
            SecureRandom().nextBytes(bytes)
            val hex = "0123456789abcdef"
            val chars = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                chars[i * 2] = hex[v ushr 4]
                chars[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(chars)
        }
    }

    private val running = AtomicBoolean(false)
    private val lastActivityElapsedMs = AtomicLong(SystemClock.elapsedRealtime())
    private val targets = ConcurrentHashMap<String, ProxyStreamTarget>()
    private val readAheadCache = ReadAheadBlockCache()
    private val activePrefetchKeys = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var sessionToken: String = generateSessionToken()

    @Volatile
    private var serverScope: CoroutineScope? = null

    @Volatile
    private var acceptJob: Job? = null

    val isRunning: Boolean
        get() = running.get() && serverSocket?.isClosed == false

    val port: Int
        get() = serverSocket?.localPort ?: -1

    fun idleMillis(): Long = (SystemClock.elapsedRealtime() - lastActivityElapsedMs.get()).coerceAtLeast(0L)

    fun touchActivity() {
        lastActivityElapsedMs.set(SystemClock.elapsedRealtime())
    }

    @Synchronized
    fun ensureStarted(): Int {
        if (isRunning && port > 0) {
            touchActivity()
            return port
        }
        stop()
        val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        socket.reuseAddress = true
        serverSocket = socket
        running.set(true)
        touchActivity()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serverScope = scope
        acceptJob = scope.launch {
            logStore.add("PROXY", "Yerel HTTP/1.1 akış köprüsü başlatıldı: 127.0.0.1:${socket.localPort}")
            while (isActive && running.get() && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    touchActivity()
                    launch { handleClientSocket(client) }
                } catch (_: IOException) {
                    if (!running.get() || socket.isClosed) break
                }
            }
        }
        return socket.localPort
    }

    @Synchronized
    fun stop() {
        if (!running.getAndSet(false) && serverSocket == null) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        serverScope?.let { runCatching { it.coroutineContext[Job]?.cancel() } }
        serverScope = null
        readAheadCache.clear()
        activePrefetchKeys.clear()
        logStore.add("PROXY", "Yerel HTTP/1.1 akış köprüsü kapatıldı")
    }

    fun registerTelegramStreamAndBuildUrl(
        vfsFileId: String,
        fileName: String,
        mimeType: String?,
        fileSize: Long
    ): String {
        val listenPort = ensureStarted()
        val resolvedMime = MimeTypeResolver.resolve(fileName, mimeType)
        targets[vfsFileId] = ProxyStreamTarget(
            fileId = vfsFileId,
            fileName = fileName,
            mimeType = resolvedMime,
            fileSize = fileSize
        )
        return "http://127.0.0.1:$listenPort/stream/$vfsFileId?token=$sessionToken"
    }

    fun registerVaultStreamAndBuildUrl(
        vaultId: String,
        fileName: String,
        mimeType: String?,
        fileSize: Long,
        localFilePath: String,
        keyBytes: ByteArray
    ): String {
        val listenPort = ensureStarted()
        val resolvedMime = MimeTypeResolver.resolve(fileName, mimeType)
        val key = "vault_$vaultId"
        targets[key] = ProxyStreamTarget(
            fileId = key,
            fileName = fileName,
            mimeType = resolvedMime,
            fileSize = fileSize,
            localVaultPath = localFilePath,
            vaultId = vaultId,
            vaultKeyBytes = keyBytes.copyOf()
        )
        return "http://127.0.0.1:$listenPort/stream/$key?token=$sessionToken"
    }

    fun invalidateStreamCache(fileId: String, globalOffset: Long = -1L, lengthBytes: Long = 2L * 1024L * 1024L) {
        if (fileId.isBlank()) return
        if (globalOffset < 0L) {
            readAheadCache.invalidateFile(fileId)
        } else {
            readAheadCache.invalidateRange(fileId, globalOffset, lengthBytes)
        }
        activePrefetchKeys.removeIf { it.startsWith("$fileId#") }
    }

    fun invalidateStreamByUrl(streamUrl: String?) {
        if (streamUrl.isNullOrBlank()) return
        val path = streamUrl.substringBefore('?').substringAfter("://", "")
        val segments = path.substringAfter('/', "").split('/').filter { it.isNotEmpty() }
        val fileId = when {
            segments.size >= 2 && segments[0] == "stream" -> segments[1]
            segments.size >= 3 && (segments[0] == "stream" || segments[0] == "tg") -> segments[2]
            else -> null
        } ?: return
        invalidateStreamCache(fileId)
    }

    private suspend fun handleClientSocket(socket: Socket) {
        socket.use { client ->
            try {
                runCatching {
                    client.tcpNoDelay = true
                    client.soTimeout = STREAM_TIMEOUT_MS.toInt()
                    client.sendBufferSize = 512 * 1024
                }
                val input = BufferedInputStream(client.getInputStream(), 16 * 1024)
                val output = BufferedOutputStream(client.getOutputStream(), 64 * 1024)

                while (running.get() && !client.isClosed) {
                    val requestLine = readAsciiLine(input) ?: break
                    if (requestLine.isBlank()) continue
                    touchActivity()

                    val parts = requestLine.split(' ')
                    if (parts.size < 2) {
                        writeSimpleError(output, 400, "Bad Request")
                        break
                    }
                    val method = parts[0].uppercase()
                    val fullTarget = parts[1]
                    val rawPath = fullTarget.substringBefore('?')
                    val rawQuery = fullTarget.substringAfter('?', "")
                    val queryToken = parseQueryParam(rawQuery, "token")

                    val headers = HashMap<String, String>()
                    var headerCount = 0
                    while (headerCount < MAX_HEADER_LINES) {
                        val line = readAsciiLine(input) ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            headers[line.substring(0, colon).trim().lowercase()] =
                                line.substring(colon + 1).trim()
                        }
                        headerCount++
                    }

                    val closeRequested = headers["connection"]?.equals("close", ignoreCase = true) == true
                    if (method != "GET" && method != "HEAD") {
                        writeSimpleError(output, 405, "Method Not Allowed")
                        break
                    }

                    val segments = rawPath.trimStart('/').split('/').filter { it.isNotEmpty() }
                    val kind = segments.firstOrNull()
                    val suppliedToken: String?
                    val fileId: String?
                    if (kind == "stream" && (segments.size == 2 || segments.size == 3) && !queryToken.isNullOrBlank()) {
                        suppliedToken = queryToken
                        fileId = segments[1]
                    } else if (segments.size >= 4 && (kind == "stream" || kind == "tg")) {
                        suppliedToken = segments[1]
                        fileId = segments[2]
                    } else {
                        writeSimpleError(output, 404, "Not Found")
                        break
                    }

                    val tokenValid = !suppliedToken.isNullOrBlank() && MessageDigest.isEqual(
                        suppliedToken.toByteArray(Charsets.UTF_8),
                        sessionToken.toByteArray(Charsets.UTF_8)
                    )
                    if (!tokenValid) {
                        writeSimpleError(output, 403, "Forbidden")
                        break
                    }

                    val target = fileId?.let { targets[it] }
                    if (target == null) {
                        writeSimpleError(output, 404, "Not Found")
                        break
                    }

                    val keepAlive = !closeRequested
                    val succeeded = if (!target.localVaultPath.isNullOrBlank()) {
                        serveVaultTarget(
                            method = method,
                            target = target,
                            rangeHeader = headers["range"],
                            keepAlive = keepAlive,
                            output = output
                        )
                    } else {
                        serveTelegramTarget(
                            method = method,
                            target = target,
                            rangeHeader = headers["range"],
                            keepAlive = keepAlive,
                            output = output
                        )
                    }
                    if (!succeeded || !keepAlive) break
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
            } catch (_: Throwable) {
            }
        }
    }

    private fun serveVaultTarget(
        method: String,
        target: ProxyStreamTarget,
        rangeHeader: String?,
        keepAlive: Boolean,
        output: BufferedOutputStream
    ): Boolean {
        val vaultPath = target.localVaultPath ?: return false
        val diskFile = File(vaultPath)
        if (!diskFile.exists()) {
            writeSimpleError(output, 404, "Vault File Not Found")
            return false
        }
        val totalSize = diskFile.length().takeIf { it > 0L } ?: target.fileSize
        if (totalSize <= 0L) {
            writeSimpleError(output, 404, "Empty Vault File")
            return false
        }

        val parsedRange = parseByteRange(rangeHeader, totalSize)
        if (parsedRange == null) {
            runCatching {
                val resp = buildString {
                    append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                    append("Content-Range: bytes */$totalSize\r\n")
                    append("Content-Length: 0\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(resp.toByteArray(Charsets.US_ASCII))
                output.flush()
            }
            return false
        }

        val contentLength = (parsedRange.end - parsedRange.start + 1L).coerceAtLeast(0L)
        try {
            writeResponseHeaders(
                output = output,
                isPartial = parsedRange.isPartial,
                mimeType = target.mimeType,
                start = parsedRange.start,
                end = parsedRange.end,
                totalSize = totalSize,
                contentLength = contentLength,
                keepAlive = keepAlive
            )
            output.flush()
        } catch (_: IOException) {
            return false
        }

        if (method == "HEAD" || contentLength == 0L) {
            return true
        }

        val isEncrypted = vaultPath.endsWith(".tgv", ignoreCase = true) &&
            target.vaultKeyBytes != null &&
            !target.vaultId.isNullOrBlank()
        val cipher = if (isEncrypted) {
            VaultCipherHelper.createCipherAtOffset(
                keyBytes = target.vaultKeyBytes!!,
                vaultId = target.vaultId!!,
                fileOffset = parsedRange.start
            )
        } else {
            null
        }

        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var remaining = contentLength
        return try {
            RandomAccessFile(diskFile, "r").use { raf ->
                raf.seek(parsedRange.start)
                while (running.get() && remaining > 0L) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val n = raf.read(buffer, 0, toRead)
                    if (n <= 0) break
                    if (cipher != null) {
                        val plain = cipher.update(buffer, 0, n)
                        if (plain != null && plain.isNotEmpty()) {
                            output.write(plain, 0, plain.size)
                        }
                    } else {
                        output.write(buffer, 0, n)
                    }
                    touchActivity()
                    remaining -= n.toLong()
                }
                if (cipher != null) {
                    val tail = runCatching { cipher.doFinal() }.getOrNull()
                    if (tail != null && tail.isNotEmpty()) {
                        output.write(tail)
                    }
                }
                output.flush()
            }
            true
        } catch (_: IOException) {
            false
        } catch (t: Throwable) {
            logStore.add("PROXY", "Şifreli kasa okuma hatası: ${t.message}")
            false
        }
    }

    private suspend fun serveTelegramTarget(
        method: String,
        target: ProxyStreamTarget,
        rangeHeader: String?,
        keepAlive: Boolean,
        output: BufferedOutputStream
    ): Boolean {
        val repo = telegramVfsRepository
        if (repo == null) {
            writeSimpleError(output, 503, "Telegram Repository Unavailable")
            return false
        }
        if (!TdLibManager.isReady() && !TdLibManager.awaitReadyIfConfigured(STREAM_TIMEOUT_MS)) {
            writeSimpleError(output, 503, "Telegram Session Not Ready")
            return false
        }

        val pair = repo.getFileWithChunks(target.fileId) ?: run {
            delay(350L)
            repo.getFileWithChunks(target.fileId)
        }
        if (pair == null || pair.second.isEmpty()) {
            writeSimpleError(output, 404, "Telegram File Not Indexed")
            return false
        }
        val vfsFile = pair.first
        val chunks = pair.second.sortedBy { it.partIndex }
        val logicalChunkSize = vfsFile.chunkSize.takeIf { it > 0L } ?: TelegriveProtocol.CHUNK_SIZE_BYTES
        val chunkStarts = HashMap<Int, Long>(chunks.size)
        var cumulative = 0L
        chunks.forEach { ch ->
            chunkStarts[ch.partIndex] = cumulative
            cumulative += if (ch.partSize > 0L) ch.partSize else logicalChunkSize
        }
        val totalSize = vfsFile.totalSize.takeIf { it > 0L }
            ?: cumulative.coerceAtLeast(target.fileSize)
        if (totalSize <= 0L) {
            writeSimpleError(output, 404, "Empty File")
            return false
        }

        val parsedRange = parseByteRange(rangeHeader, totalSize)
        if (parsedRange == null) {
            runCatching {
                val resp = buildString {
                    append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                    append("Content-Range: bytes */$totalSize\r\n")
                    append("Content-Length: 0\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(resp.toByteArray(Charsets.US_ASCII))
                output.flush()
            }
            return false
        }

        val contentLength = (parsedRange.end - parsedRange.start + 1L).coerceAtLeast(0L)
        try {
            writeResponseHeaders(
                output = output,
                isPartial = parsedRange.isPartial,
                mimeType = target.mimeType,
                start = parsedRange.start,
                end = parsedRange.end,
                totalSize = totalSize,
                contentLength = contentLength,
                keepAlive = keepAlive
            )
            output.flush()
        } catch (_: IOException) {
            return false
        }

        if (method == "HEAD" || contentLength == 0L) {
            return true
        }

        val slices = TelegramRangeMapper.mapRangeToChunks(
            chunks = chunks,
            logicalChunkSize = logicalChunkSize,
            rangeStart = parsedRange.start,
            rangeEnd = parsedRange.end
        )
        if (slices.isEmpty()) {
            return true
        }

        val acquiredTdFileIds = LinkedHashSet<Int>()
        val clientDisconnected = AtomicBoolean(false)
        val buffer = ByteArray(STREAM_BUFFER_BYTES)

        try {
            for (slice in slices) {
                val chunk = slice.chunk
                val chunkGlobalStart = chunkStarts[chunk.partIndex] ?: (chunk.partIndex.toLong() * logicalChunkSize)
                val chunkTotalSize = chunk.partSize.takeIf { it > 0L } ?: logicalChunkSize
                val chunkListIndex = chunks.indexOfFirst { it.partIndex == chunk.partIndex }.coerceAtLeast(0)

                // Launch parallel head/tail (moov / PAT-PMT) + 2-chunk lookahead prefetch on separate chunks
                if (chunks.size > 1) {
                    scheduleMultiChunkPrefetch(
                        vfsFile = vfsFile,
                        chunks = chunks,
                        chunkStarts = chunkStarts,
                        activeChunkIdx = chunkListIndex,
                        totalSize = totalSize,
                        repo = repo
                    )
                }

                var cursorInChunk = slice.offsetInChunk
                var remainingInSlice = slice.bytesToRead
                var tdFileResolved: org.drinkless.tdlib.TdApi.File? = null
                var effectiveChunkTotalSize = chunkTotalSize
                var zeroProgressLoops = 0
                var stallRecoveryRefreshes = 0

                while (running.get() && remainingInSlice > 0L) {
                    val currentGlobalOffset = chunkGlobalStart + cursorInChunk
                    val cachedBytes = readAheadCache.getSlice(
                        fileId = vfsFile.fileId,
                        globalOffset = currentGlobalOffset,
                        maxBytes = remainingInSlice
                    )
                    if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                        output.write(cachedBytes)
                        output.flush()
                        touchActivity()
                        val readLen = cachedBytes.size.toLong()
                        cursorInChunk += readLen
                        remainingInSlice -= readLen
                        zeroProgressLoops = 0
                        continue
                    }

                    val tdFile = tdFileResolved ?: TdLibManager.resolveDocumentFile(
                        chatId = vfsFile.channelId,
                        tdMessageId = chunk.tdMessageId,
                        remoteFileId = chunk.telegramFileId,
                        cachedTdFileId = chunk.tdFileId
                    ).also { resolved ->
                        tdFileResolved = resolved
                        if (resolved.id != chunk.tdFileId && chunk.rowId > 0L) {
                            repo.updateChunkTdFileId(chunk.rowId, resolved.id)
                        }
                        if (acquiredTdFileIds.add(resolved.id)) {
                            TdLibManager.acquireStreamReader(resolved.id)
                        }
                        effectiveChunkTotalSize = chunk.partSize.takeIf { it > 0L }
                            ?: resolved.size.takeIf { it > 0L }
                            ?: logicalChunkSize
                    }

                    val readyStep = minOf(TDLIB_READY_SLICE_BYTES, remainingInSlice)
                    val windowLimit = minOf(
                        TDLIB_PREFETCH_WINDOW_BYTES,
                        (effectiveChunkTotalSize - cursorInChunk).coerceAtLeast(readyStep)
                    )

                    val fileState = try {
                        TdLibManager.ensureSliceAvailableWithRetry(
                            fileId = tdFile.id,
                            offset = cursorInChunk,
                            minBytes = readyStep,
                            windowLimit = windowLimit,
                            priority = 32,
                            totalTimeoutMs = STREAM_TIMEOUT_MS,
                            maxAttempts = 3,
                            abortCheck = { !running.get() || clientDisconnected.get() }
                        )
                    } catch (t: Throwable) {
                        if (!clientDisconnected.get() && running.get()) {
                            readAheadCache.invalidateRange(vfsFile.fileId, currentGlobalOffset, windowLimit)
                            val reResolved = runCatching {
                                TdLibManager.resolveDocumentFile(
                                    chatId = vfsFile.channelId,
                                    tdMessageId = chunk.tdMessageId,
                                    remoteFileId = chunk.telegramFileId,
                                    cachedTdFileId = 0
                                )
                            }.getOrNull()
                            if (reResolved != null) {
                                if (reResolved.id != tdFile.id) {
                                    if (acquiredTdFileIds.remove(tdFile.id)) {
                                        TdLibManager.releaseStreamReader(tdFile.id)
                                    }
                                    tdFileResolved = reResolved
                                    if (acquiredTdFileIds.add(reResolved.id)) {
                                        TdLibManager.acquireStreamReader(reResolved.id)
                                    }
                                    if (chunk.rowId > 0L) {
                                        repo.updateChunkTdFileId(chunk.rowId, reResolved.id)
                                    }
                                } else {
                                    tdFileResolved = reResolved
                                }
                                if (stallRecoveryRefreshes < 3) {
                                    stallRecoveryRefreshes++
                                    continue
                                }
                            }
                        }
                        throw t
                    }

                    val local = fileState.local
                    val localPath = local?.path
                    if (localPath.isNullOrBlank()) {
                        throw IOException("TDLib yerel akış dosyası boş")
                    }

                    val diskFile = File(localPath)
                    val diskAvailEnd = if (local.isDownloadingCompleted) {
                        effectiveChunkTotalSize
                    } else {
                        (local.downloadOffset + local.downloadedPrefixSize).coerceAtMost(effectiveChunkTotalSize)
                    }
                    val diskDlStart = if (local.isDownloadingCompleted) 0L else local.downloadOffset
                    val availableBytesInWindow = (diskAvailEnd - cursorInChunk).coerceAtMost(remainingInSlice)
                    if (availableBytesInWindow <= 0L || !diskFile.exists() || diskFile.length() <= cursorInChunk) {
                        zeroProgressLoops++
                        if (zeroProgressLoops >= 6) {
                            zeroProgressLoops = 0
                            readAheadCache.invalidateRange(vfsFile.fileId, currentGlobalOffset, READ_AHEAD_BLOCK_BYTES * 2L)
                            if (stallRecoveryRefreshes >= 4) {
                                throw IOException("TDLib akışı ilerlemedi, taze bağlantı gerekiyor (offset=$currentGlobalOffset)")
                            }
                            stallRecoveryRefreshes++
                            if (acquiredTdFileIds.remove(tdFile.id)) {
                                TdLibManager.releaseStreamReader(tdFile.id)
                            }
                            tdFileResolved = TdLibManager.resolveDocumentFile(
                                chatId = vfsFile.channelId,
                                tdMessageId = chunk.tdMessageId,
                                remoteFileId = chunk.telegramFileId,
                                cachedTdFileId = 0
                            ).also { fresh ->
                                if (acquiredTdFileIds.add(fresh.id)) {
                                    TdLibManager.acquireStreamReader(fresh.id)
                                }
                                if (fresh.id != chunk.tdFileId && chunk.rowId > 0L) {
                                    repo.updateChunkTdFileId(chunk.rowId, fresh.id)
                                }
                            }
                            logStore.add("PROXY", "Akış duraklaması algılandı, TDLib file_reference yenilendi (offset=$currentGlobalOffset)")
                        } else {
                            delay(150L)
                        }
                        continue
                    }

                    val startCursor = cursorInChunk
                    var streamedNow = 0L
                    RandomAccessFile(diskFile, "r").use { raf ->
                        raf.seek(cursorInChunk)
                        var toStream = availableBytesInWindow
                        while (running.get() && toStream > 0L) {
                            val chunkRead = minOf(buffer.size.toLong(), toStream).toInt()
                            val n = raf.read(buffer, 0, chunkRead)
                            if (n <= 0) break
                            output.write(buffer, 0, n)
                            touchActivity()
                            cursorInChunk += n.toLong()
                            remainingInSlice -= n.toLong()
                            toStream -= n.toLong()
                            streamedNow += n.toLong()
                        }
                        if (streamedNow > 0L) {
                            captureCompletedBlocks(
                                fileId = vfsFile.fileId,
                                raf = raf,
                                chunkGlobalStart = chunkGlobalStart,
                                chunkTotalSize = effectiveChunkTotalSize,
                                totalFileSize = totalSize,
                                availStartInChunk = diskDlStart,
                                availEndInChunk = minOf(diskAvailEnd, diskFile.length()),
                                rangeStartInChunk = startCursor,
                                rangeEndInChunk = cursorInChunk
                            )
                        }
                    }
                    if (streamedNow == 0L) {
                        zeroProgressLoops++
                        if (zeroProgressLoops >= 6) {
                            zeroProgressLoops = 0
                            readAheadCache.invalidateRange(vfsFile.fileId, currentGlobalOffset, READ_AHEAD_BLOCK_BYTES * 2L)
                            if (stallRecoveryRefreshes >= 4) {
                                throw IOException("TDLib dosyası okunamadı, yeniden bağlanılıyor (offset=$currentGlobalOffset)")
                            }
                            stallRecoveryRefreshes++
                            if (acquiredTdFileIds.remove(tdFile.id)) {
                                TdLibManager.releaseStreamReader(tdFile.id)
                            }
                            tdFileResolved = TdLibManager.resolveDocumentFile(
                                chatId = vfsFile.channelId,
                                tdMessageId = chunk.tdMessageId,
                                remoteFileId = chunk.telegramFileId,
                                cachedTdFileId = 0
                            ).also { fresh ->
                                if (acquiredTdFileIds.add(fresh.id)) {
                                    TdLibManager.acquireStreamReader(fresh.id)
                                }
                                if (fresh.id != chunk.tdFileId && chunk.rowId > 0L) {
                                    repo.updateChunkTdFileId(chunk.rowId, fresh.id)
                                }
                            }
                        } else {
                            delay(150L)
                        }
                    } else {
                        zeroProgressLoops = 0
                        stallRecoveryRefreshes = 0
                        output.flush()
                    }
                }
            }
            return true
        } catch (_: IOException) {
            clientDisconnected.set(true)
            return false
        } catch (t: Throwable) {
            clientDisconnected.set(true)
            logStore.add("PROXY", "Telegram Range akışı durduruldu: ${t.message}")
            return false
        } finally {
            acquiredTdFileIds.forEach { fid ->
                TdLibManager.releaseStreamReader(fid)
            }
        }
    }

    private fun captureCompletedBlocks(
        fileId: String,
        raf: RandomAccessFile,
        chunkGlobalStart: Long,
        chunkTotalSize: Long,
        totalFileSize: Long,
        availStartInChunk: Long,
        availEndInChunk: Long,
        rangeStartInChunk: Long,
        rangeEndInChunk: Long
    ) {
        val firstGlobalBlock = ((chunkGlobalStart + rangeStartInChunk) / READ_AHEAD_BLOCK_BYTES) * READ_AHEAD_BLOCK_BYTES
        val lastGlobalOffset = chunkGlobalStart + (rangeEndInChunk - 1L).coerceAtLeast(rangeStartInChunk)
        var blockGlobal = firstGlobalBlock
        while (blockGlobal <= lastGlobalOffset) {
            val blockEndGlobal = minOf(blockGlobal + READ_AHEAD_BLOCK_BYTES, totalFileSize)
            val blockInChunkStart = blockGlobal - chunkGlobalStart
            val blockInChunkEnd = blockEndGlobal - chunkGlobalStart
            if (blockInChunkStart >= availStartInChunk &&
                blockInChunkEnd <= availEndInChunk &&
                blockInChunkEnd <= chunkTotalSize &&
                !readAheadCache.hasBlock(fileId, blockGlobal)
            ) {
                val len = (blockInChunkEnd - blockInChunkStart).toInt()
                if (len > 0) {
                    val data = ByteArray(len)
                    runCatching {
                        raf.seek(blockInChunkStart)
                        raf.readFully(data)
                        readAheadCache.putBlock(fileId, blockGlobal, data, totalFileSize)
                    }
                }
            }
            blockGlobal += READ_AHEAD_BLOCK_BYTES
        }
    }

    private fun scheduleMultiChunkPrefetch(
        vfsFile: TelegramVfsFileEntity,
        chunks: List<TelegramVfsChunkEntity>,
        chunkStarts: Map<Int, Long>,
        activeChunkIdx: Int,
        totalSize: Long,
        repo: TelegramVfsRepository
    ) {
        val scope = serverScope ?: return
        val dedupeKey = "${vfsFile.fileId}#$activeChunkIdx"
        if (!activePrefetchKeys.add(dedupeKey)) return

        scope.launch(Dispatchers.IO) {
            try {
                val targetsToPrefetch = LinkedHashSet<Int>()
                // Priority 1: tail chunk (moov / PAT-PMT probe) if distinct from active chunk
                if (chunks.lastIndex != activeChunkIdx && chunks.lastIndex >= 0) {
                    targetsToPrefetch.add(chunks.lastIndex)
                }
                // Priority 2: head chunk if distinct from active chunk
                if (activeChunkIdx != 0) {
                    targetsToPrefetch.add(0)
                }
                // Priority 3: next 2 upcoming chunks in parallel (512 KB - 1 MB each)
                for (offsetIdx in 1..2) {
                    val nextIdx = activeChunkIdx + offsetIdx
                    if (nextIdx in chunks.indices) {
                        targetsToPrefetch.add(nextIdx)
                    }
                }

                targetsToPrefetch.map { targetIdx ->
                    async {
                        val ch = chunks[targetIdx]
                        val chStartGlobal = chunkStarts[ch.partIndex] ?: return@async
                        val chSize = ch.partSize.takeIf { it > 0L }
                            ?: vfsFile.chunkSize.takeIf { it > 0L }
                            ?: TelegriveProtocol.CHUNK_SIZE_BYTES
                        val isTailTarget = targetIdx == chunks.lastIndex && targetIdx != 0
                        val reqLen = minOf(HEAD_TAIL_PREFETCH_BYTES, chSize)
                        val reqOffsetInChunk = if (isTailTarget) (chSize - reqLen).coerceAtLeast(0L) else 0L
                        val targetGlobalBlock = ((chStartGlobal + reqOffsetInChunk) / READ_AHEAD_BLOCK_BYTES) * READ_AHEAD_BLOCK_BYTES
                        if (readAheadCache.hasBlock(vfsFile.fileId, targetGlobalBlock)) return@async

                        val tdFile = runCatching {
                            TdLibManager.resolveDocumentFile(
                                chatId = vfsFile.channelId,
                                tdMessageId = ch.tdMessageId,
                                remoteFileId = ch.telegramFileId,
                                cachedTdFileId = ch.tdFileId
                            )
                        }.getOrNull() ?: return@async

                        if (tdFile.id != ch.tdFileId && ch.rowId > 0L) {
                            runCatching { repo.updateChunkTdFileId(ch.rowId, tdFile.id) }
                        }

                        val fetched = TdLibManager.prefetchChunkSlice(
                            fileId = tdFile.id,
                            offset = reqOffsetInChunk,
                            bytes = reqLen,
                            priority = if (isTailTarget || targetIdx == 0) 24 else 16,
                            timeoutMs = 25_000L
                        ) ?: return@async

                        val local = fetched.local ?: return@async
                        val path = local.path.takeIf { it.isNotBlank() } ?: return@async
                        val diskFile = File(path)
                        if (!diskFile.exists()) return@async

                        val availEnd = if (local.isDownloadingCompleted) chSize else (local.downloadOffset + local.downloadedPrefixSize).coerceAtMost(chSize)
                        val availStart = if (local.isDownloadingCompleted) 0L else local.downloadOffset
                        RandomAccessFile(diskFile, "r").use { raf ->
                            captureCompletedBlocks(
                                fileId = vfsFile.fileId,
                                raf = raf,
                                chunkGlobalStart = chStartGlobal,
                                chunkTotalSize = chSize,
                                totalFileSize = totalSize,
                                availStartInChunk = availStart,
                                availEndInChunk = minOf(availEnd, diskFile.length()),
                                rangeStartInChunk = reqOffsetInChunk,
                                rangeEndInChunk = (reqOffsetInChunk + reqLen).coerceAtMost(chSize)
                            )
                        }
                    }
                }.awaitAll()
            } finally {
                scope.launch {
                    delay(10_000L)
                    activePrefetchKeys.remove(dedupeKey)
                }
            }
        }
    }

    private class ReadAheadBlockCache {
        private val lock = Any()
        private val ringBlocks = object : LinkedHashMap<Pair<String, Long>, ByteArray>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, Long>, ByteArray>?): Boolean {
                return size > MAX_RING_BLOCKS
            }
        }
        private val pinnedHeadTail = object : LinkedHashMap<String, HashMap<Long, ByteArray>>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, HashMap<Long, ByteArray>>?): Boolean {
                return size > MAX_PINNED_HEAD_TAIL_FILES
            }
        }

        private fun isHeadOrTailBlock(blockOffset: Long, totalSize: Long): Boolean {
            if (blockOffset < HEAD_TAIL_PREFETCH_BYTES) return true
            return totalSize > HEAD_TAIL_PREFETCH_BYTES &&
                (blockOffset + READ_AHEAD_BLOCK_BYTES) > (totalSize - HEAD_TAIL_PREFETCH_BYTES)
        }

        fun hasBlock(fileId: String, blockOffset: Long): Boolean = synchronized(lock) {
            pinnedHeadTail[fileId]?.containsKey(blockOffset) == true ||
                ringBlocks.containsKey(fileId to blockOffset)
        }

        fun getSlice(fileId: String, globalOffset: Long, maxBytes: Long): ByteArray? = synchronized(lock) {
            if (maxBytes <= 0L || globalOffset < 0L) return null
            val blockOffset = (globalOffset / READ_AHEAD_BLOCK_BYTES) * READ_AHEAD_BLOCK_BYTES
            val block = pinnedHeadTail[fileId]?.get(blockOffset) ?: ringBlocks[fileId to blockOffset] ?: return null
            val insideOffset = (globalOffset - blockOffset).toInt()
            if (insideOffset < 0 || insideOffset >= block.size) return null
            val copyLen = minOf(maxBytes, (block.size - insideOffset).toLong()).toInt()
            if (copyLen <= 0) return null
            return block.copyOfRange(insideOffset, insideOffset + copyLen)
        }

        fun putBlock(fileId: String, blockOffset: Long, data: ByteArray, totalSize: Long) = synchronized(lock) {
            if (isHeadOrTailBlock(blockOffset, totalSize)) {
                val perFile = pinnedHeadTail.getOrPut(fileId) { HashMap(6) }
                perFile[blockOffset] = data
            }
            ringBlocks[fileId to blockOffset] = data
        }

        fun invalidateRange(fileId: String, globalOffset: Long, lengthBytes: Long) = synchronized(lock) {
            if (lengthBytes <= 0L) return@synchronized
            val startBlock = (globalOffset.coerceAtLeast(0L) / READ_AHEAD_BLOCK_BYTES) * READ_AHEAD_BLOCK_BYTES
            val endBlock = ((globalOffset.coerceAtLeast(0L) + lengthBytes) / READ_AHEAD_BLOCK_BYTES) * READ_AHEAD_BLOCK_BYTES
            var block = startBlock
            while (block <= endBlock) {
                ringBlocks.remove(fileId to block)
                pinnedHeadTail[fileId]?.remove(block)
                block += READ_AHEAD_BLOCK_BYTES
            }
        }

        fun invalidateFile(fileId: String) = synchronized(lock) {
            ringBlocks.keys.removeIf { it.first == fileId }
            pinnedHeadTail.remove(fileId)
        }

        fun clear() = synchronized(lock) {
            ringBlocks.clear()
            pinnedHeadTail.clear()
        }
    }

    private fun parseQueryParam(rawQuery: String, key: String): String? {
        if (rawQuery.isBlank()) return null
        return rawQuery.split('&').firstNotNullOfOrNull { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0 && pair.substring(0, eq) == key) {
                runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull()
            } else {
                null
            }
        }
    }

    private fun writeResponseHeaders(
        output: BufferedOutputStream,
        isPartial: Boolean,
        mimeType: String,
        start: Long,
        end: Long,
        totalSize: Long,
        contentLength: Long,
        keepAlive: Boolean
    ) {
        val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
        val sb = StringBuilder(256)
        sb.append(statusLine).append("\r\n")
        sb.append("Content-Type: ").append(mimeType).append("\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        if (isPartial && totalSize > 0L) {
            sb.append("Content-Range: bytes ").append(start).append('-').append(end)
                .append('/').append(totalSize).append("\r\n")
        }
        if (contentLength >= 0L) {
            sb.append("Content-Length: ").append(contentLength).append("\r\n")
        }
        sb.append("Cache-Control: no-store\r\n")
        sb.append("Connection: ").append(if (keepAlive) "keep-alive" else "close").append("\r\n")
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    private fun writeSimpleError(output: BufferedOutputStream, code: Int, reason: String) {
        runCatching {
            val resp = "HTTP/1.1 $code $reason\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            output.write(resp.toByteArray(Charsets.US_ASCII))
            output.flush()
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val sb = StringBuilder(128)
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (sb.isEmpty()) null else sb.toString()
            }
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                sb.append(b.toChar())
                if (sb.length > 4096) break
            }
        }
        return sb.toString()
    }
}
