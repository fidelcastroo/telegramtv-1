package com.telegramplus.media

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Pure Kotlin zero-re-encode soft-subtitle MP4 remuxer.
// Keeps original video & audio bitstreams 100% untouched (passthrough, 0% quality loss) and appends
// a standards-compliant 3GPP Timed Text ('tx3g' / 'sbtl') subtitle track into the MP4 container
// using 64-bit co64 chunk offsets so ExoPlayer, VLC, MX Player, and desktop players display it natively.
object Mp4SoftSubMuxer {

    private const val SUBTITLE_TIMESCALE = 1000 // 1 ms ticks

    private data class Tx3gSample(
        val durationMs: Long,
        val payload: ByteArray
    )

    fun muxSoftSubtitlesIntoMp4(
        inputMp4: File,
        outputMp4: File,
        cues: List<SubtitleCue>,
        languageIso639: String = "tur",
        trackName: String = "Türkçe"
    ) {
        if (!inputMp4.exists() || inputMp4.length() < 16L) {
            throw IOException("Gömülü altyazı için geçerli MP4 dosyası bulunamadı")
        }
        if (cues.isEmpty()) {
            throw IOException("Altyazı dosyasında geçerli satır bulunamadı")
        }

        val samples = buildTimelineSamples(cues)
        val totalSubtitleDurationMs = samples.sumOf { it.durationMs }.coerceAtLeast(1000L)

        // Build contiguous subtitle mdat payload + relative sample offsets
        val subMdatPayloadOut = ByteArrayOutputStream(samples.size * 48)
        val relativeOffsets = LongArray(samples.size)
        val sampleSizes = IntArray(samples.size)
        for (i in samples.indices) {
            relativeOffsets[i] = subMdatPayloadOut.size().toLong()
            subMdatPayloadOut.write(samples[i].payload)
            sampleSizes[i] = samples[i].payload.size
        }
        val subMdatPayload = subMdatPayloadOut.toByteArray()
        val subMdatBox = Mp4CoverInjector.wrapBox("mdat", subMdatPayload)

        FileInputStream(inputMp4).use { fis ->
            val inChannel = fis.channel
            val fileSize = inChannel.size()
            val boxes = Mp4CoverInjector.parseTopLevelBoxes(inChannel, fileSize)
            val moovBox = boxes.firstOrNull { it.type == "moov" }
                ?: throw IOException("MP4 içinde 'moov' atomu bulunamadı (yalnızca MP4/M4V gömülü remux destekler)")

            val moovPayloadSize = (moovBox.size - moovBox.headerSize).toInt()
            val origMoovPayload = Mp4CoverInjector.readExact(inChannel, moovBox.offset + moovBox.headerSize, moovPayloadSize)
            val moovChildren = Mp4CoverInjector.parseChildBoxes(origMoovPayload)

            val mvhdChild = moovChildren.firstOrNull { it.type == "mvhd" }
                ?: throw IOException("MP4 içinde 'mvhd' başlığı bulunamadı")
            val (mvhdTimescale, nextTrackId) = parseMvhdTimescaleAndNextTrackId(mvhdChild.payload)
            val updatedMvhd = updateMvhdNextTrackId(mvhdChild.payload, nextTrackId + 1)

            // Layout strategy: copy all non-moov top-level boxes verbatim first, then append subMdatBox,
            // then append the updated moovBox at the end!
            // If moov originally preceded mdat, all original boxes after moov shift LEFT by (-moovBox.size).
            val mdatBox = boxes.firstOrNull { it.type == "mdat" }
            val originalShiftDelta = if (mdatBox != null && moovBox.offset < mdatBox.offset) {
                -moovBox.size
            } else {
                0L
            }

            // Compute exact file offset where subMdatPayload begins
            var nonMoovBytesTotal = 0L
            for (b in boxes) {
                if (!(b.offset == moovBox.offset && b.type == "moov")) {
                    nonMoovBytesTotal += b.size
                }
            }
            val subMdatDataStartOffset = nonMoovBytesTotal + 8L // 8-byte mdat header

            val subtitleTrakBox = buildTx3gTrakBox(
                trackId = nextTrackId,
                mvhdTimescale = mvhdTimescale,
                durationMs = totalSubtitleDurationMs,
                samples = samples,
                sampleSizes = sampleSizes,
                absoluteSampleOffsets = LongArray(samples.size) { idx -> subMdatDataStartOffset + relativeOffsets[idx] },
                languageIso639 = languageIso639,
                trackName = trackName
            )

            // Assemble new moov payload with shifted existing tracks + new subtitle track
            val newMoovOut = ByteArrayOutputStream(origMoovPayload.size + subtitleTrakBox.size + 128)
            for (child in moovChildren) {
                when (child.type) {
                    "mvhd" -> newMoovOut.write(Mp4CoverInjector.wrapBox("mvhd", updatedMvhd))
                    "trak" -> {
                        val shiftedTrakPayload = if (originalShiftDelta != 0L) {
                            Mp4CoverInjector.adjustChunkOffsetsInContainer(child.payload, originalShiftDelta)
                        } else {
                            child.payload
                        }
                        newMoovOut.write(Mp4CoverInjector.wrapBox("trak", shiftedTrakPayload))
                    }
                    else -> newMoovOut.write(child.rawBox)
                }
            }
            newMoovOut.write(subtitleTrakBox)
            val newMoovBox = Mp4CoverInjector.wrapBox("moov", newMoovOut.toByteArray())

            // Stream original non-moov boxes verbatim (512 KB chunks, zero re-encode), then subMdat, then moov
            FileOutputStream(outputMp4).use { fos ->
                val outChannel = fos.channel
                for (box in boxes) {
                    if (box.offset == moovBox.offset && box.type == "moov") continue
                    Mp4CoverInjector.copyRange(inChannel, outChannel, box.offset, box.size)
                }
                Mp4CoverInjector.writeAll(outChannel, ByteBuffer.wrap(subMdatBox))
                Mp4CoverInjector.writeAll(outChannel, ByteBuffer.wrap(newMoovBox))
                fos.flush()
            }
        }
    }

    private fun buildTimelineSamples(cues: List<SubtitleCue>): List<Tx3gSample> {
        val result = ArrayList<Tx3gSample>(cues.size * 2)
        var cursorMs = 0L
        for (cue in cues) {
            val start = cue.startMs.coerceAtLeast(cursorMs)
            val end = cue.endMs.coerceAtLeast(start + 100L)
            if (start > cursorMs) {
                result.add(Tx3gSample(durationMs = start - cursorMs, payload = encodeTx3gSample("")))
            }
            result.add(Tx3gSample(durationMs = end - start, payload = encodeTx3gSample(cue.text)))
            cursorMs = end
        }
        // Trailing empty sample clears the final subtitle line cleanly
        result.add(Tx3gSample(durationMs = 500L, payload = encodeTx3gSample("")))
        return result
    }

    private fun encodeTx3gSample(text: String): ByteArray {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        val clampedLen = utf8.size.coerceAtMost(0xFFFF)
        val out = ByteArray(2 + clampedLen)
        out[0] = ((clampedLen ushr 8) and 0xFF).toByte()
        out[1] = (clampedLen and 0xFF).toByte()
        if (clampedLen > 0) {
            System.arraycopy(utf8, 0, out, 2, clampedLen)
        }
        return out
    }

    private fun parseMvhdTimescaleAndNextTrackId(payload: ByteArray): Pair<Int, Int> {
        val bb = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val version = bb.get().toInt() and 0xFF
        val timescale = if (version == 1) {
            bb.position(20)
            bb.int
        } else {
            bb.position(12)
            bb.int
        }.coerceAtLeast(1)
        val nextTrackIdPos = if (version == 1) 108 else 96
        val nextTrackId = if (payload.size >= nextTrackIdPos + 4) {
            bb.position(nextTrackIdPos)
            bb.int.coerceAtLeast(2)
        } else {
            3
        }
        return timescale to nextTrackId
    }

    private fun updateMvhdNextTrackId(payload: ByteArray, newNextTrackId: Int): ByteArray {
        val copy = payload.copyOf()
        val version = copy[0].toInt() and 0xFF
        val pos = if (version == 1) 108 else 96
        if (copy.size >= pos + 4) {
            ByteBuffer.wrap(copy, pos, 4).order(ByteOrder.BIG_ENDIAN).putInt(newNextTrackId)
        }
        return copy
    }

    private fun buildTx3gTrakBox(
        trackId: Int,
        mvhdTimescale: Int,
        durationMs: Long,
        samples: List<Tx3gSample>,
        sampleSizes: IntArray,
        absoluteSampleOffsets: LongArray,
        languageIso639: String,
        trackName: String
    ): ByteArray {
        val tkhdDuration = ((durationMs.toDouble() / 1000.0) * mvhdTimescale.toDouble()).toLong().coerceAtLeast(1L)

        // tkhd (version 0, flags = 3 enabled+in_movie)
        val tkhd = ByteBuffer.allocate(84).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0x00000003) // version 0 + flags
            putInt(0) // creation_time
            putInt(0) // modification_time
            putInt(trackId)
            putInt(0) // reserved
            putInt(tkhdDuration.coerceAtMost(0x7FFFFFFFL).toInt())
            putLong(0L) // reserved[2]
            putShort(0) // layer
            putShort(0) // alternate_group
            putShort(0) // volume
            putShort(0) // reserved
            // Unity matrix (36 bytes)
            putInt(0x00010000); putInt(0); putInt(0)
            putInt(0); putInt(0x00010000); putInt(0)
            putInt(0); putInt(0); putInt(0x40000000)
            putInt(1280 shl 16) // width 1280.0
            putInt(120 shl 16)  // height 120.0
        }.array()

        // mdhd (version 0, timescale = 1000)
        val mdhd = ByteBuffer.allocate(24).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0)
            putInt(0)
            putInt(0)
            putInt(SUBTITLE_TIMESCALE)
            putInt(durationMs.coerceAtMost(0x7FFFFFFFL).toInt())
            putShort(packIso639Language(languageIso639).toShort())
            putShort(0)
        }.array()

        // hdlr ('sbtl')
        val nameBytes = (trackName + "\u0000").toByteArray(Charsets.UTF_8)
        val hdlr = ByteArrayOutputStream(24 + nameBytes.size).apply {
            write(ByteArray(8)) // version/flags + pre_defined
            write("sbtl".toByteArray(Charsets.ISO_8859_1))
            write(ByteArray(12)) // reserved[3]
            write(nameBytes)
        }.toByteArray()

        // nmhd (Null Media Header for subtitles)
        val nmhd = Mp4CoverInjector.wrapBox("nmhd", ByteArray(4))

        // dinf -> dref -> url (self-contained)
        val urlBox = Mp4CoverInjector.wrapBox("url ", ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(1).array())
        val drefPayload = ByteArrayOutputStream(8 + urlBox.size).apply {
            write(ByteArray(4)) // version/flags
            write(Mp4CoverInjector.intToBytes(1)) // entry_count = 1
            write(urlBox)
        }.toByteArray()
        val dinf = Mp4CoverInjector.wrapBox("dinf", Mp4CoverInjector.wrapBox("dref", drefPayload))

        // stsd -> tx3g sample entry
        val ftabPayload = ByteArrayOutputStream(16).apply {
            write(byteArrayOf(0, 1)) // entry count = 1
            write(byteArrayOf(0, 1)) // font ID = 1
            val fontName = "Sans-Serif".toByteArray(Charsets.US_ASCII)
            write(fontName.size)
            write(fontName)
        }.toByteArray()
        val ftabBox = Mp4CoverInjector.wrapBox("ftab", ftabPayload)
        val tx3gPayload = ByteArrayOutputStream(40 + ftabBox.size).apply {
            write(ByteArray(6)) // reserved
            write(byteArrayOf(0, 1)) // data_reference_index = 1
            write(Mp4CoverInjector.intToBytes(0)) // displayFlags
            write(1) // horizontal justification (center)
            write(byteArrayOf((-1).toByte())) // vertical justification (bottom)
            write(byteArrayOf(0, 0, 0, 0)) // bgColorRGBA (transparent)
            // defaultTextBox (top, left, bottom, right)
            write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).apply {
                putShort(0); putShort(0); putShort(120); putShort(1280)
            }.array())
            // defaultStyle (startChar, endChar, fontID, faceStyle, fontSize, RGBA white)
            write(ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN).apply {
                putShort(0); putShort(0); putShort(1)
                put(0); put(22) // 22pt
                put(0xFF.toByte()); put(0xFF.toByte()); put(0xFF.toByte()); put(0xFF.toByte())
            }.array())
            write(ftabBox)
        }.toByteArray()
        val tx3gBox = Mp4CoverInjector.wrapBox("tx3g", tx3gPayload)
        val stsdPayload = ByteArrayOutputStream(8 + tx3gBox.size).apply {
            write(ByteArray(4))
            write(Mp4CoverInjector.intToBytes(1))
            write(tx3gBox)
        }.toByteArray()

        // stts (time-to-sample: 1 entry per sample)
        val sttsBuf = ByteBuffer.allocate(8 + samples.size * 8).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0)
            putInt(samples.size)
            for (s in samples) {
                putInt(1)
                putInt(s.durationMs.coerceAtMost(0x7FFFFFFFL).toInt())
            }
        }

        // stsc (1 sample per chunk for clean 1:1 co64 lookup)
        val stscBuf = ByteBuffer.allocate(8 + 12).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0)
            putInt(1)
            putInt(1) // first_chunk
            putInt(1) // samples_per_chunk
            putInt(1) // sample_description_index
        }

        // stsz
        val stszBuf = ByteBuffer.allocate(12 + sampleSizes.size * 4).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0)
            putInt(0) // variable sample sizes
            putInt(sampleSizes.size)
            for (sz in sampleSizes) putInt(sz)
        }

        // co64 (64-bit chunk offsets — handles 4 GB–100 GB+ MP4s cleanly)
        val co64Buf = ByteBuffer.allocate(8 + absoluteSampleOffsets.size * 8).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0)
            putInt(absoluteSampleOffsets.size)
            for (off in absoluteSampleOffsets) putLong(off)
        }

        val stblPayload = ByteArrayOutputStream().apply {
            write(Mp4CoverInjector.wrapBox("stsd", stsdPayload))
            write(Mp4CoverInjector.wrapBox("stts", sttsBuf.array()))
            write(Mp4CoverInjector.wrapBox("stsc", stscBuf.array()))
            write(Mp4CoverInjector.wrapBox("stsz", stszBuf.array()))
            write(Mp4CoverInjector.wrapBox("co64", co64Buf.array()))
        }.toByteArray()

        val minfPayload = ByteArrayOutputStream().apply {
            write(nmhd)
            write(dinf)
            write(Mp4CoverInjector.wrapBox("stbl", stblPayload))
        }.toByteArray()

        val mdiaPayload = ByteArrayOutputStream().apply {
            write(Mp4CoverInjector.wrapBox("mdhd", mdhd))
            write(Mp4CoverInjector.wrapBox("hdlr", hdlr))
            write(Mp4CoverInjector.wrapBox("minf", minfPayload))
        }.toByteArray()

        val trakPayload = ByteArrayOutputStream().apply {
            write(Mp4CoverInjector.wrapBox("tkhd", tkhd))
            write(Mp4CoverInjector.wrapBox("mdia", mdiaPayload))
        }.toByteArray()

        return Mp4CoverInjector.wrapBox("trak", trakPayload)
    }

    private fun packIso639Language(lang: String): Int {
        val code = lang.lowercase().padEnd(3, 'a').take(3)
        val c1 = (code[0].code - 0x60) and 0x1F
        val c2 = (code[1].code - 0x60) and 0x1F
        val c3 = (code[2].code - 0x60) and 0x1F
        return (c1 shl 10) or (c2 shl 5) or c3
    }
}
