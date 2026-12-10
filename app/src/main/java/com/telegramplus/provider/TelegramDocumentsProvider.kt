package com.telegramplus.provider

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.system.ErrnoException
import android.system.OsConstants
import com.telegramplus.R
import com.telegramplus.TelegramTvApplication
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.telegram.TdLibManager
import com.telegramplus.telegram.TelegramRangeMapper
import com.telegramplus.telegram.TelegramVfsIndexSerializer
import com.telegramplus.telegram.TelegramVfsRepository
import com.telegramplus.telegram.TelegriveProtocol
import com.telegramplus.util.MimeTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

class TelegramDocumentsProvider : DocumentsProvider() {

    companion object {
        private const val ROOT_ID = "telegrive"
        private const val ROOT_DOC_ID = "root"

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_MIME_TYPES,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_DOCUMENT_ID
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
            Document.COLUMN_SIZE
        )

        fun authority(context: Context): String = "${context.packageName}.documents"

        fun buildDocumentUri(context: Context, fileId: String): Uri {
            return DocumentsContract.buildDocumentUri(authority(context), fileId)
        }
    }

    private lateinit var proxyThread: HandlerThread
    private lateinit var proxyHandler: Handler

    override fun onCreate(): Boolean {
        proxyThread = HandlerThread("TelegramSafProxyStream").apply {
            isDaemon = true
            start()
        }
        proxyHandler = Handler(proxyThread.looper)
        return true
    }

    private fun appContainer() =
        (context?.applicationContext as? TelegramTvApplication)?.container
            ?: throw IllegalStateException("TelegramTvApplication başlatılamadı")

    override fun getDocumentType(documentId: String): String {
        if (documentId == ROOT_DOC_ID) return Document.MIME_TYPE_DIR
        val file = runBlocking(Dispatchers.IO) {
            runCatching { appContainer().telegramVfsRepository.getByFileId(documentId) }.getOrNull()
        } ?: return "application/octet-stream"
        return if (file.isFolder) Document.MIME_TYPE_DIR else MimeTypeResolver.resolve(file.fileName, file.mimeType)
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val cols = projection ?: DEFAULT_ROOT_PROJECTION
        val cursor = MatrixCursor(cols)
        val container = runCatching { appContainer() }.getOrNull() ?: return cursor
        val settings = runBlocking(Dispatchers.IO) {
            runCatching { container.settingsStore.current() }.getOrNull()
        }
        if (settings?.isTelegramConnected == true) {
            cursor.newRow().apply {
                add(Root.COLUMN_ROOT_ID, ROOT_ID)
                add(Root.COLUMN_DOCUMENT_ID, ROOT_DOC_ID)
                add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
                add(Root.COLUMN_TITLE, "Telegram TV")
                add(Root.COLUMN_SUMMARY, settings.telegramAccountName.ifBlank { "TG TV+ Bulut" })
                add(Root.COLUMN_MIME_TYPES, "*/*")
                add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_SEARCH)
            }
        }
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val cols = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(cols)
        if (documentId == ROOT_DOC_ID) {
            cursor.newRow().apply {
                add(Document.COLUMN_DOCUMENT_ID, ROOT_DOC_ID)
                add(Document.COLUMN_DISPLAY_NAME, "TG TV+")
                add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
                add(Document.COLUMN_FLAGS, 0)
                add(Document.COLUMN_SIZE, null)
                add(Document.COLUMN_LAST_MODIFIED, System.currentTimeMillis())
            }
            return cursor
        }

        val file = runBlocking(Dispatchers.IO) {
            runCatching { appContainer().telegramVfsRepository.getByFileId(documentId) }.getOrNull()
        } ?: throw FileNotFoundException("TG TV+ dosyası bulunamadı: $documentId")

        includeEntryRow(cursor, file)
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val cols = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(cols)
        val repo = appContainer().telegramVfsRepository

        val folderPath = if (parentDocumentId == ROOT_DOC_ID) {
            "/"
        } else {
            runBlocking(Dispatchers.IO) {
                val folderEntity = repo.getByFileId(parentDocumentId)
                if (folderEntity != null) TelegramVfsIndexSerializer.childFolderPath(folderEntity.folderPath, folderEntity.fileName) else "/"
            }
        }

        val children: List<TelegramVfsFileEntity> = runBlocking(Dispatchers.IO) {
            try {
                repo.listFolderEntries(folderPath)
            } catch (e: Exception) {
                emptyList()
            }
        }

        children.forEach { includeEntryRow(cursor, it) }
        return cursor
    }

    override fun querySearchDocuments(
        rootId: String,
        query: String,
        projection: Array<out String>?
    ): Cursor {
        val cols = projection ?: DEFAULT_DOCUMENT_PROJECTION
        val cursor = MatrixCursor(cols)
        val repo = appContainer().telegramVfsRepository
        val results: List<TelegramVfsFileEntity> = runBlocking(Dispatchers.IO) {
            try {
                repo.searchActive(query)
            } catch (e: Exception) {
                emptyList()
            }
        }
        results.forEach { includeEntryRow(cursor, it) }
        return cursor
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        if (mode.contains('w', ignoreCase = true)) {
            throw UnsupportedOperationException("Telegram TV SAF sağlayıcısı salt okunur akış modunu destekler.")
        }
        val ctx = context ?: throw FileNotFoundException("Provider bağlamı hazır değil")
        if (documentId == ROOT_DOC_ID) {
            throw FileNotFoundException("Klasör doğrudan açılamaz")
        }

        val container = appContainer()
        val repo = container.telegramVfsRepository
        val pair = runBlocking(Dispatchers.IO) {
            repo.getFileWithChunks(documentId)
        } ?: throw FileNotFoundException("TG TV+ dosyası bulunamadı: $documentId")

        val vfsFile = pair.first
        if (vfsFile.isFolder) {
            throw FileNotFoundException("Klasör akış olarak açılamaz")
        }
        val chunks = pair.second.sortedBy { it.partIndex }
        if (chunks.isEmpty()) {
            throw FileNotFoundException("Dosya parçaları bulunamadı: ${vfsFile.fileName}")
        }
        val totalSize = vfsFile.totalSize.takeIf { it > 0L } ?: chunks.sumOf { it.partSize }
        if (totalSize <= 0L) {
            throw FileNotFoundException("Dosya boyutu boş: ${vfsFile.fileName}")
        }

        val storageManager = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val callback = TelegramSafProxyCallback(
            repo = repo,
            vfsFile = vfsFile,
            chunks = chunks,
            fileSize = totalSize
        )
        signal?.setOnCancelListener { callback.cancel() }

        return try {
            storageManager.openProxyFileDescriptor(
                ParcelFileDescriptor.MODE_READ_ONLY,
                callback,
                proxyHandler
            )
        } catch (e: IOException) {
            throw FileNotFoundException("Akış başlatılamadı: ${e.message}")
        }
    }

    private fun includeEntryRow(cursor: MatrixCursor, file: TelegramVfsFileEntity) {
        val resolvedMime = if (file.isFolder) {
            Document.MIME_TYPE_DIR
        } else {
            MimeTypeResolver.resolve(file.fileName, file.mimeType)
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, file.fileId)
            add(Document.COLUMN_DISPLAY_NAME, file.fileName)
            add(Document.COLUMN_MIME_TYPE, resolvedMime)
            add(Document.COLUMN_FLAGS, 0)
            add(Document.COLUMN_SIZE, if (file.isFolder) null else file.totalSize)
            add(Document.COLUMN_LAST_MODIFIED, file.updatedAt)
        }
    }
}

private class TelegramSafProxyCallback(
    private val repo: TelegramVfsRepository,
    private val vfsFile: TelegramVfsFileEntity,
    private val chunks: List<com.telegramplus.data.local.TelegramVfsChunkEntity>,
    private val fileSize: Long
) : ProxyFileDescriptorCallback() {

    private val cancelled = AtomicBoolean(false)
    private val acquiredTdIds = LinkedHashSet<Int>()

    fun cancel() {
        cancelled.set(true)
    }

    override fun onGetSize(): Long = fileSize

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
        if (cancelled.get()) throw ErrnoException("onRead", OsConstants.EBADF)
        if (offset < 0L || size < 0) throw ErrnoException("onRead", OsConstants.EINVAL)
        if (offset >= fileSize || size == 0) return 0

        val bytesWanted = minOf(size.toLong(), fileSize - offset).toInt()
        val logicalChunkSize = vfsFile.chunkSize.takeIf { it > 0L } ?: TelegriveProtocol.CHUNK_SIZE_BYTES
        val slices = TelegramRangeMapper.mapRangeToChunks(
            chunks = chunks,
            logicalChunkSize = logicalChunkSize,
            rangeStart = offset,
            rangeEnd = offset + bytesWanted - 1L
        )
        if (slices.isEmpty()) return 0

        return try {
            var written = 0
            runBlocking(Dispatchers.IO) {
                if (!TdLibManager.isReady() && !TdLibManager.awaitReadyIfConfigured(15_000L)) {
                    throw IOException("Telegram oturumu hazır değil")
                }
                for (slice in slices) {
                    val chunk = slice.chunk
                    val tdFile = TdLibManager.resolveDocumentFile(
                        chatId = vfsFile.channelId,
                        tdMessageId = chunk.tdMessageId,
                        remoteFileId = chunk.telegramFileId,
                        cachedTdFileId = chunk.tdFileId
                    )
                    if (tdFile.id != chunk.tdFileId && chunk.rowId > 0L) {
                        repo.updateChunkTdFileId(chunk.rowId, tdFile.id)
                    }
                    synchronized(acquiredTdIds) {
                        if (acquiredTdIds.add(tdFile.id)) {
                            TdLibManager.acquireStreamReader(tdFile.id)
                        }
                    }
                    val step = minOf(slice.bytesToRead, (bytesWanted - written).toLong())
                    val state = TdLibManager.ensureSliceAvailable(
                        fileId = tdFile.id,
                        offset = slice.offsetInChunk,
                        minBytes = step,
                        windowLimit = maxOf(step, 512L * 1024L),
                        priority = 32,
                        abortCheck = { cancelled.get() }
                    )
                    val path = state.local?.path ?: throw IOException("TDLib akış yolu boş")
                    RandomAccessFile(File(path), "r").use { raf ->
                        raf.seek(slice.offsetInChunk)
                        var left = step.toInt()
                        while (left > 0) {
                            val n = raf.read(data, written, left)
                            if (n <= 0) break
                            written += n
                            left -= n
                        }
                    }
                }
            }
            written
        } catch (e: IOException) {
            throw ErrnoException("onRead", OsConstants.EIO, e)
        }
    }

    override fun onRelease() {
        cancelled.set(true)
        synchronized(acquiredTdIds) {
            acquiredTdIds.forEach { fid ->
                TdLibManager.releaseStreamReader(fid)
            }
            acquiredTdIds.clear()
        }
    }
}
