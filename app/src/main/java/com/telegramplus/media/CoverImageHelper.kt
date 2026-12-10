package com.telegramplus.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

data class PreparedCoverAssets(
    val fullJpegBytes: ByteArray,          // Up to 1280px longest edge, aspect ratio preserved
    val driveHintBase64UrlSafe: String     // <= 240px URL-safe Base64 JPEG for Drive contentHints.thumbnail
)

// Aspect-ratio-preserving cover photo encoder and video frame grabber.
// Never crops or distorts the chosen cover image or captured video frame.
object CoverImageHelper {

    private const val FULL_COVER_MAX_EDGE = 1280
    private const val DRIVE_HINT_MAX_EDGE = 240

    suspend fun prepareCoverFromUri(context: Context, imageUri: Uri): PreparedCoverAssets =
        withContext(Dispatchers.IO) {
            val bitmap = decodeScaledBitmapFromUri(context, imageUri, FULL_COVER_MAX_EDGE)
                ?: throw IOException("Seçilen görsel okunamadı")
            try {
                encodePreparedCover(bitmap)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

    suspend fun prepareCoverFromBitmap(bitmap: Bitmap): PreparedCoverAssets =
        withContext(Dispatchers.IO) {
            encodePreparedCover(bitmap)
        }

    suspend fun prepareCoverFromBytes(bytes: ByteArray): PreparedCoverAssets =
        withContext(Dispatchers.IO) {
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IOException("Görsel baytları okunamadı")
            try {
                encodePreparedCover(bitmap)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

    // Captures an exact frame at positionUs from either a local content:// URI or an authenticated Drive stream URL
    suspend fun grabVideoFrame(
        context: Context,
        localUri: Uri? = null,
        remoteUrl: String? = null,
        headers: Map<String, String> = emptyMap(),
        positionMs: Long
    ): Pair<Bitmap?, Long> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            when {
                localUri != null -> retriever.setDataSource(context, localUri)
                !remoteUrl.isNullOrBlank() -> retriever.setDataSource(remoteUrl, headers)
                else -> return@withContext null to 0L
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val targetUs = (positionMs.coerceAtLeast(0L)) * 1000L
            val frame = retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            frame to durationMs
        } catch (_: Exception) {
            null to 0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun saveBitmapToTempCoverUri(context: Context, bitmap: Bitmap): Uri {
        val dir = File(context.cacheDir, "pending_covers").apply { mkdirs() }
        val file = File(dir, "cover_${System.currentTimeMillis()}.jpg")
        val scaled = scalePreservingAspectRatio(bitmap, FULL_COVER_MAX_EDGE)
        file.outputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        return Uri.fromFile(file)
    }

    private fun encodePreparedCover(source: Bitmap): PreparedCoverAssets {
        val fullBmp = scalePreservingAspectRatio(source, FULL_COVER_MAX_EDGE)
        val fullOut = ByteArrayOutputStream()
        fullBmp.compress(Bitmap.CompressFormat.JPEG, 88, fullOut)
        val fullBytes = fullOut.toByteArray()

        val hintBmp = scalePreservingAspectRatio(fullBmp, DRIVE_HINT_MAX_EDGE)
        val hintOut = ByteArrayOutputStream()
        hintBmp.compress(Bitmap.CompressFormat.JPEG, 78, hintOut)
        val hintBase64 = Base64.encodeToString(
            hintOut.toByteArray(),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

        if (hintBmp !== fullBmp && !hintBmp.isRecycled) hintBmp.recycle()
        if (fullBmp !== source && !fullBmp.isRecycled) fullBmp.recycle()

        return PreparedCoverAssets(
            fullJpegBytes = fullBytes,
            driveHintBase64UrlSafe = hintBase64
        )
    }

    private fun decodeScaledBitmapFromUri(context: Context, uri: Uri, maxEdge: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openUriInputStream(context, uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) {
            return openUriInputStream(context, uri)?.use { BitmapFactory.decodeStream(it) }
        }
        var inSampleSize = 1
        while ((origW / inSampleSize) > maxEdge * 2 || (origH / inSampleSize) > maxEdge * 2) {
            inSampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return openUriInputStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }

    private fun openUriInputStream(context: Context, uri: Uri) =
        if (uri.scheme == "file") {
            File(uri.path.orEmpty()).takeIf { it.exists() }?.inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }

    private fun scalePreservingAspectRatio(source: Bitmap, maxEdge: Int): Bitmap {
        val w = source.width
        val h = source.height
        val longest = maxOf(w, h)
        if (longest <= maxEdge) return source
        val scale = maxEdge.toFloat() / longest.toFloat()
        val dstW = (w * scale).toInt().coerceAtLeast(1)
        val dstH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, dstW, dstH, true)
    }
}
