package com.telegramplus.telegram

import com.telegramplus.data.local.TelegramVfsChunkEntity

data class ChunkByteSlice(
    val chunk: TelegramVfsChunkEntity,
    val offsetInChunk: Long,
    val bytesToRead: Long
)

data class AlignedMtProtoWindow(
    val alignedOffset: Long,
    val alignedLimit: Int,
    val skipLeadingBytes: Int,
    val takeBytes: Int
)

/**
 * Pure mathematical byte-range mapper for multi-chunk Telegram VFS files (e.g. 100 GB / 1 TB split across 1.9 GB parts).
 * Translates any global HTTP Range [startByte, endByte] into exact chunk slices and 4096-byte aligned MTProto upload.getFile calls.
 */
object TelegramRangeMapper {

    const val CHUNK_SIZE_512_MIB = 536_870_912L
    const val MTPROTO_ALIGN = 4096L
    const val MTPROTO_DOWNLOAD_BLOCK_SIZE = 512 * 1024 // 512 KB (multiple of 4096, <= 1 MB Telegram limit)

    fun mapGlobalOffsetToPart(
        globalOffset: Long,
        chunkSize: Long = CHUNK_SIZE_512_MIB
    ): Pair<Int, Long> {
        if (globalOffset <= 0L || chunkSize <= 0L) return 0 to 0L
        val partIndex = (globalOffset / chunkSize).toInt()
        val partOffset = globalOffset % chunkSize
        return partIndex to partOffset
    }

    fun mapRangeToChunks(
        chunks: List<TelegramVfsChunkEntity>,
        logicalChunkSize: Long,
        rangeStart: Long,
        rangeEnd: Long
    ): List<ChunkByteSlice> {
        if (chunks.isEmpty() || rangeEnd < rangeStart || rangeStart < 0L) return emptyList()
        val sorted = chunks.sortedBy { it.partIndex }

        // Build cumulative chunk byte spans so both uniform 1.9 GB chunks and variable chunks map cleanly
        val spans = ArrayList<Pair<Long, Long>>(sorted.size)
        var cursor = 0L
        sorted.forEach { chunk ->
            val len = if (chunk.partSize > 0L) chunk.partSize else logicalChunkSize
            spans.add(cursor to (cursor + len - 1L))
            cursor += len
        }

        val slices = mutableListOf<ChunkByteSlice>()
        for (i in sorted.indices) {
            val (chunkStart, chunkEnd) = spans[i]
            if (rangeEnd < chunkStart || rangeStart > chunkEnd) continue

            val overlapStart = maxOf(rangeStart, chunkStart)
            val overlapEnd = minOf(rangeEnd, chunkEnd)
            val offsetInChunk = overlapStart - chunkStart
            val length = overlapEnd - overlapStart + 1L
            if (length > 0L) {
                slices.add(
                    ChunkByteSlice(
                        chunk = sorted[i],
                        offsetInChunk = offsetInChunk,
                        bytesToRead = length
                    )
                )
            }
        }
        return slices
    }

    /**
     * Aligns an unaligned [offsetInChunk] + [remainingInSlice] into MTProto `upload.getFile`
     * 4096-byte alignment constraints (`offset % 4096 == 0`, `limit` divisible by 4096 up to 512 KB).
     */
    fun alignForUploadGetFile(
        offsetInChunk: Long,
        remainingInSlice: Long,
        blockSize: Int = MTPROTO_DOWNLOAD_BLOCK_SIZE
    ): AlignedMtProtoWindow {
        val alignedOffset = (offsetInChunk / MTPROTO_ALIGN) * MTPROTO_ALIGN
        val leadingSkip = (offsetInChunk - alignedOffset).toInt()
        val desiredMax = minOf(remainingInSlice, (blockSize - leadingSkip).toLong().coerceAtLeast(1L)).toInt()
        // Telegram requires limit to be divisible by 4096 (and <= 1048576) and `offset % limit == 0` is safe when aligned to 4096/blockSize!
        // Note: Telegram's strictest rule is offset % 4096 == 0 and limit == 4096 * k (e.g., 524288 = 512 KB, or 4096 * N).
        // Using fixed 512 KB when reading large blocks or exact 4096-rounded limit ensures universal server acceptance.
        val rawNeeded = leadingSkip + desiredMax
        val roundedUp = (((rawNeeded + MTPROTO_ALIGN - 1L) / MTPROTO_ALIGN) * MTPROTO_ALIGN)
            .toInt()
            .coerceAtMost(1024 * 1024)
            .coerceAtLeast(MTPROTO_ALIGN.toInt())

        // Ensure alignedLimit is a power of 2 or divisor of 1 MB for strict Telegram DC compatibility:
        // Valid Telegram upload.getFile limits must divide 1 MB (4096, 8192, 16384, 32768, 65536, 131072, 262144, 524288, 1048576)
        // AND offset % limit == 0 is satisfied if we align offset to the chosen power-of-2 block or read 512 KB if offset % 524288 == 0,
        // otherwise pick the largest power-of-2 <= 524288 that divides alignedOffset!
        val validLimit = largestValidBlockForOffset(alignedOffset, maxOf(roundedUp, blockSize))
        val clampedLead = (offsetInChunk - alignedOffset).toInt()
        val take = minOf(remainingInSlice, (validLimit - clampedLead).toLong()).toInt().coerceAtLeast(1)

        return AlignedMtProtoWindow(
            alignedOffset = alignedOffset,
            alignedLimit = validLimit,
            skipLeadingBytes = clampedLead,
            takeBytes = take
        )
    }

    private fun largestValidBlockForOffset(alignedOffset: Long, targetSize: Int): Int {
        val powers = intArrayOf(524288, 262144, 131072, 65536, 32768, 16384, 8192, 4096)
        for (p in powers) {
            if (p <= targetSize && (alignedOffset % p.toLong()) == 0L) {
                return p
            }
        }
        return 4096
    }
}
