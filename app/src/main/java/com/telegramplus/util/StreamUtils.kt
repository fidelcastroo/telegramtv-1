package com.telegramplus.util

import java.io.IOException
import java.io.InputStream

object StreamUtils {
    fun exactSkip(
        input: InputStream,
        bytesToSkip: Long,
        abortCheck: () -> Boolean = { false }
    ) {
        var remaining = bytesToSkip
        val discardBuffer = ByteArray(64 * 1024)
        while (remaining > 0L) {
            if (abortCheck()) throw IOException("Akış atlama iptal edildi")
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
                continue
            }
            val toRead = minOf(discardBuffer.size.toLong(), remaining).toInt()
            val read = input.read(discardBuffer, 0, toRead)
            if (read == -1) {
                throw IOException("Akış sonuna erken ulaşıldı ($remaining bayt kaldı)")
            }
            remaining -= read.toLong()
        }
    }
}
