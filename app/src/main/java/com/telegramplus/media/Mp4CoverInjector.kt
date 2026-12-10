package com.telegramplus.media

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

// Pure Kotlin 64-bit streaming ISO BMFF (MP4/M4V) cover art injector.
// Writes JPEG/PNG artwork into moov/udta/meta/ilst/covr with ZERO re-encoding and ZERO quality loss.
// Automatically adjusts 32-bit stco / 64-bit co64 chunk offsets (upgrading stco -> co64 past 4 GB)
// whenever moov precedes mdat, while streaming mdat in 512 KB chunks so 4 GB–100 GB videos never OOM.
object Mp4CoverInjector {

    private const val STREAM_CHUNK_BYTES = 512 * 1024
    private const val MAX_MOOV_BYTES = 64L * 1024L * 1024L // Safety cap for metadata box

    data class TopBox(
        val type: String,
        val offset: Long,
        val size: Long,
        val headerSize: Int
    )

    fun injectCover(
        inputFile: File,
        outputFile: File,
        coverImageBytes: ByteArray,
        isPng: Boolean = false
    ) {
        if (!inputFile.exists() || inputFile.length() < 16L) {
            throw IOException("Geçersiz MP4 kaynak dosyası")
        }
        if (coverImageBytes.isEmpty()) {
            throw IOException("Kapak görseli boş")
        }

        FileInputStream(inputFile).use { fis ->
            val inChannel = fis.channel
            val fileSize = inChannel.size()
            val boxes = parseTopLevelBoxes(inChannel, fileSize)

            val moovBox = boxes.firstOrNull { it.type == "moov" }
                ?: throw IOException("MP4 içinde 'moov' atomu bulunamadı")
            if (moovBox.size > MAX_MOOV_BYTES) {
                throw IOException("MP4 meta veri bloğu beklenenden büyük")
            }

            val mdatBox = boxes.firstOrNull { it.type == "mdat" }
            val moovBeforeMdat = mdatBox != null && moovBox.offset < mdatBox.offset

            // Read ONLY the moov payload into memory (never mdat!)
            val moovPayloadSize = (moovBox.size - moovBox.headerSize).toInt()
            val originalMoovPayload = readExact(inChannel, moovBox.offset + moovBox.headerSize, moovPayloadSize)

            // Build updated moov payload with udta -> meta -> hdlr + ilst -> covr -> data
            val rawUpdatedPayload = rebuildMoovWithCover(originalMoovPayload, coverImageBytes, isPng)
            var finalMoovBox = wrapBox("moov", rawUpdatedPayload)

            if (moovBeforeMdat) {
                // Adjust stco / co64 chunk offsets to account for exact moov size delta.
                // Run up to 2 passes in case upgrading stco -> co64 changes moov size further.
                var workingPayload = rawUpdatedPayload
                repeat(2) {
                    val candidateBox = wrapBox("moov", workingPayload)
                    val delta = candidateBox.size.toLong() - moovBox.size
                    val adjusted = adjustChunkOffsetsInContainer(workingPayload, delta)
                    val adjustedBox = wrapBox("moov", adjusted)
                    if (adjustedBox.size == candidateBox.size) {
                        finalMoovBox = adjustedBox
                        return@repeat
                    }
                    workingPayload = adjusted
                    finalMoovBox = adjustedBox
                }
            }

            // Stream all boxes sequentially into outputFile with 512 KB buffer (zero OOM)
            FileOutputStream(outputFile).use { fos ->
                val outChannel = fos.channel
                for (box in boxes) {
                    if (box.offset == moovBox.offset && box.type == "moov") {
                        writeAll(outChannel, ByteBuffer.wrap(finalMoovBox))
                    } else {
                        copyRange(inChannel, outChannel, box.offset, box.size)
                    }
                }
                fos.flush()
            }
        }
    }

    internal fun parseTopLevelBoxes(channel: FileChannel, fileSize: Long): List<TopBox> {
        val result = ArrayList<TopBox>()
        var pos = 0L
        val headerBuf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)

        while (pos + 8L <= fileSize) {
            headerBuf.clear()
            headerBuf.limit(8)
            readFully(channel, headerBuf, pos)
            headerBuf.flip()

            val size32 = headerBuf.int.toLong() and 0xFFFFFFFFL
            val typeBytes = ByteArray(4)
            headerBuf.get(typeBytes)
            val type = String(typeBytes, Charsets.ISO_8859_1)

            val (actualSize, headerSize) = when (size32) {
                0L -> (fileSize - pos) to 8
                1L -> {
                    if (pos + 16L > fileSize) break
                    headerBuf.clear()
                    headerBuf.limit(8)
                    readFully(channel, headerBuf, pos + 8L)
                    headerBuf.flip()
                    headerBuf.long to 16
                }
                else -> size32 to 8
            }

            if (actualSize < headerSize.toLong() || pos + actualSize > fileSize) {
                throw IOException("Bozuk MP4 kutu boyutu ($type @ $pos)")
            }
            result.add(TopBox(type, pos, actualSize, headerSize))
            pos += actualSize
        }
        return result
    }

    internal fun rebuildMoovWithCover(
        moovPayload: ByteArray,
        coverBytes: ByteArray,
        isPng: Boolean
    ): ByteArray {
        val children = parseChildBoxes(moovPayload)
        val out = ByteArrayOutputStream(moovPayload.size + coverBytes.size + 512)
        var udtaFound = false

        for (child in children) {
            if (child.type == "udta") {
                udtaFound = true
                val updatedUdtaPayload = rebuildUdtaWithCover(child.payload, coverBytes, isPng)
                out.write(wrapBox("udta", updatedUdtaPayload))
            } else {
                out.write(child.rawBox)
            }
        }

        if (!udtaFound) {
            val udtaPayload = buildMetaWithCover(null, coverBytes, isPng)
            out.write(wrapBox("udta", udtaPayload))
        }
        return out.toByteArray()
    }

    private fun rebuildUdtaWithCover(
        udtaPayload: ByteArray,
        coverBytes: ByteArray,
        isPng: Boolean
    ): ByteArray {
        val children = parseChildBoxes(udtaPayload)
        val out = ByteArrayOutputStream(udtaPayload.size + coverBytes.size + 256)
        var metaFound = false
        for (child in children) {
            if (child.type == "meta") {
                metaFound = true
                out.write(buildMetaWithCover(child.payload, coverBytes, isPng))
            } else {
                out.write(child.rawBox)
            }
        }
        if (!metaFound) {
            out.write(buildMetaWithCover(null, coverBytes, isPng))
        }
        return out.toByteArray()
    }

    private fun buildMetaWithCover(
        existingMetaPayload: ByteArray?,
        coverBytes: ByteArray,
        isPng: Boolean
    ): ByteArray {
        val out = ByteArrayOutputStream(coverBytes.size + 256)
        // FullBox version + flags = 4 zero bytes
        out.write(ByteArray(4))

        val covrAtom = buildCovrBox(coverBytes, isPng)
        if (existingMetaPayload == null || existingMetaPayload.size <= 4) {
            out.write(buildMdirHdlrBox())
            out.write(wrapBox("ilst", covrAtom))
            return wrapBox("meta", out.toByteArray())
        }

        val metaChildren = parseChildBoxes(existingMetaPayload.copyOfRange(4, existingMetaPayload.size))
        var hasHdlr = false
        var hasIlst = false
        for (child in metaChildren) {
            when (child.type) {
                "hdlr" -> {
                    hasHdlr = true
                    out.write(child.rawBox)
                }
                "ilst" -> {
                    hasIlst = true
                    val ilstChildren = parseChildBoxes(child.payload)
                    val ilstOut = ByteArrayOutputStream(child.payload.size + covrAtom.size)
                    for (item in ilstChildren) {
                        if (item.type != "covr") {
                            ilstOut.write(item.rawBox)
                        }
                    }
                    ilstOut.write(covrAtom)
                    out.write(wrapBox("ilst", ilstOut.toByteArray()))
                }
                else -> out.write(child.rawBox)
            }
        }
        if (!hasHdlr) {
            val existing = out.toByteArray()
            val fixed = ByteArrayOutputStream(existing.size + 40)
            fixed.write(ByteArray(4))
            fixed.write(buildMdirHdlrBox())
            fixed.write(existing, 4, existing.size - 4)
            if (!hasIlst) fixed.write(wrapBox("ilst", covrAtom))
            return wrapBox("meta", fixed.toByteArray())
        }
        if (!hasIlst) {
            out.write(wrapBox("ilst", covrAtom))
        }
        return wrapBox("meta", out.toByteArray())
    }

    private fun buildMdirHdlrBox(): ByteArray {
        val payload = ByteArrayOutputStream(36)
        payload.write(ByteArray(4)) // version/flags
        payload.write(ByteArray(4)) // pre_defined
        payload.write("mdir".toByteArray(Charsets.ISO_8859_1)) // handler_type
        payload.write("appl".toByteArray(Charsets.ISO_8859_1)) // reserved[0]
        payload.write(ByteArray(8)) // reserved[1..2]
        payload.write(0) // empty null-terminated name
        return wrapBox("hdlr", payload.toByteArray())
    }

    private fun buildCovrBox(imageBytes: ByteArray, isPng: Boolean): ByteArray {
        val dataPayload = ByteArrayOutputStream(8 + imageBytes.size)
        // data box indicator: type=13 (JPEG) or 14 (PNG) in 4 bytes + 4-byte locale (0)
        val typeInt = if (isPng) 14 else 13
        dataPayload.write(intToBytes(typeInt))
        dataPayload.write(ByteArray(4))
        dataPayload.write(imageBytes)
        val dataBox = wrapBox("data", dataPayload.toByteArray())
        return wrapBox("covr", dataBox)
    }

    internal fun adjustChunkOffsetsInContainer(containerPayload: ByteArray, delta: Long): ByteArray {
        if (delta == 0L) return containerPayload
        val children = parseChildBoxes(containerPayload)
        val out = ByteArrayOutputStream(containerPayload.size + 64)

        for (child in children) {
            when (child.type) {
                "trak", "mdia", "minf", "stbl", "edts" -> {
                    val updated = adjustChunkOffsetsInContainer(child.payload, delta)
                    out.write(wrapBox(child.type, updated))
                }
                "stco" -> {
                    out.write(adjustStcoBox(child.payload, delta))
                }
                "co64" -> {
                    out.write(adjustCo64Box(child.payload, delta))
                }
                else -> out.write(child.rawBox)
            }
        }
        return out.toByteArray()
    }

    private fun adjustStcoBox(payload: ByteArray, delta: Long): ByteArray {
        if (payload.size < 8) return wrapBox("stco", payload)
        val bb = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val versionFlags = bb.int
        val entryCount = bb.int
        val shifted = LongArray(entryCount)
        var needs64 = false
        for (i in 0 until entryCount) {
            val orig = bb.int.toLong() and 0xFFFFFFFFL
            val next = (orig + delta).coerceAtLeast(0L)
            shifted[i] = next
            if (next > 0xFFFFFFFFL) needs64 = true
        }
        return if (needs64) {
            val out = ByteBuffer.allocate(8 + entryCount * 8).order(ByteOrder.BIG_ENDIAN)
            out.putInt(versionFlags)
            out.putInt(entryCount)
            for (v in shifted) out.putLong(v)
            wrapBox("co64", out.array())
        } else {
            val out = ByteBuffer.allocate(8 + entryCount * 4).order(ByteOrder.BIG_ENDIAN)
            out.putInt(versionFlags)
            out.putInt(entryCount)
            for (v in shifted) out.putInt(v.toInt())
            wrapBox("stco", out.array())
        }
    }

    private fun adjustCo64Box(payload: ByteArray, delta: Long): ByteArray {
        if (payload.size < 8) return wrapBox("co64", payload)
        val bb = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val versionFlags = bb.int
        val entryCount = bb.int
        val out = ByteBuffer.allocate(8 + entryCount * 8).order(ByteOrder.BIG_ENDIAN)
        out.putInt(versionFlags)
        out.putInt(entryCount)
        for (i in 0 until entryCount) {
            val orig = bb.long
            out.putLong((orig + delta).coerceAtLeast(0L))
        }
        return wrapBox("co64", out.array())
    }

    internal data class MemBox(
        val type: String,
        val rawBox: ByteArray,
        val payload: ByteArray
    )

    internal fun parseChildBoxes(data: ByteArray): List<MemBox> {
        val result = ArrayList<MemBox>()
        var offset = 0
        while (offset + 8 <= data.size) {
            val bb = ByteBuffer.wrap(data, offset, 8).order(ByteOrder.BIG_ENDIAN)
            val size32 = bb.int.toLong() and 0xFFFFFFFFL
            val type = String(data, offset + 4, 4, Charsets.ISO_8859_1)
            val (boxSize, headerSize) = when (size32) {
                0L -> (data.size - offset).toLong() to 8
                1L -> {
                    if (offset + 16 > data.size) break
                    val extSize = ByteBuffer.wrap(data, offset + 8, 8).order(ByteOrder.BIG_ENDIAN).long
                    extSize to 16
                }
                else -> size32 to 8
            }
            if (boxSize < headerSize || offset + boxSize > data.size) break
            val intSize = boxSize.toInt()
            val raw = data.copyOfRange(offset, offset + intSize)
            val payload = data.copyOfRange(offset + headerSize, offset + intSize)
            result.add(MemBox(type, raw, payload))
            offset += intSize
        }
        return result
    }

    internal fun wrapBox(type: String, payload: ByteArray): ByteArray {
        val totalSize = 8L + payload.size.toLong()
        val out = ByteArray(totalSize.toInt())
        val bb = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(totalSize.toInt())
        bb.put(type.toByteArray(Charsets.ISO_8859_1), 0, 4)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    internal fun intToBytes(value: Int): ByteArray {
        return ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(value).array()
    }

    internal fun readExact(channel: FileChannel, offset: Long, length: Int): ByteArray {
        val buf = ByteBuffer.allocate(length)
        readFully(channel, buf, offset)
        return buf.array()
    }

    internal fun readFully(channel: FileChannel, buf: ByteBuffer, startOffset: Long) {
        var pos = startOffset
        while (buf.hasRemaining()) {
            val read = channel.read(buf, pos)
            if (read == -1) throw IOException("MP4 dosyası beklenenden erken sona erdi")
            pos += read.toLong()
        }
    }

    internal fun writeAll(channel: FileChannel, buf: ByteBuffer) {
        while (buf.hasRemaining()) {
            channel.write(buf)
        }
    }

    internal fun copyRange(src: FileChannel, dst: FileChannel, startOffset: Long, byteCount: Long) {
        val buf = ByteBuffer.allocate(STREAM_CHUNK_BYTES)
        var pos = startOffset
        var remaining = byteCount
        while (remaining > 0L) {
            buf.clear()
            val toRead = minOf(buf.capacity().toLong(), remaining).toInt()
            buf.limit(toRead)
            val read = src.read(buf, pos)
            if (read == -1) throw IOException("MP4 kopyalama sırasında dosya beklenenden erken bitti")
            buf.flip()
            writeAll(dst, buf)
            pos += read.toLong()
            remaining -= read.toLong()
        }
    }
}
