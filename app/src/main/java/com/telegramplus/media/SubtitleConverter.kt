package com.telegramplus.media

import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

// Pure Kotlin universal subtitle parser & converter supporting .srt, .vtt, and .ass/.ssa.
// Automatically detects UTF-8 vs Windows-1254 (Turkish) encoding, strips ASS style tags,
// emits clean UTF-8 WebVTT, and supports live timestamp shifting (-5s .. +5s) for ExoPlayer sync.
object SubtitleConverter {

    private val SRT_TIME_REGEX =
        Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val VTT_SHORT_TIME_REGEX =
        Regex("""(\d{1,2}):(\d{2})\.(\d{1,3})\s*-->\s*(\d{1,2}):(\d{2})\.(\d{1,3})""")
    private val ASS_TAG_REGEX = Regex("""\{[^}]*\}""")
    private val HTML_TAG_REGEX = Regex("""<[^>]+>""")

    fun decodeBestEffortText(rawBytes: ByteArray): String {
        val cleanBytes = if (rawBytes.size >= 3 &&
            rawBytes[0] == 0xEF.toByte() &&
            rawBytes[1] == 0xBB.toByte() &&
            rawBytes[2] == 0xBF.toByte()
        ) {
            rawBytes.copyOfRange(3, rawBytes.size)
        } else {
            rawBytes
        }

        // Strict UTF-8 check first; fall back to Windows-1254 (Turkish) if invalid UTF-8 sequences exist
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            utf8Decoder.decode(java.nio.ByteBuffer.wrap(cleanBytes)).toString()
        } catch (_: Exception) {
            val cp1254 = runCatching { Charset.forName("windows-1254") }.getOrDefault(Charsets.ISO_8859_1)
            String(cleanBytes, cp1254)
        }
    }

    fun parseToCues(rawText: String, fileName: String): List<SubtitleCue> {
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n").trimStart('\uFEFF')
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".ass") || lower.endsWith(".ssa") || normalized.contains("[Events]") -> {
                parseAss(normalized)
            }
            else -> {
                parseSrtOrVtt(normalized)
            }
        }.sortedBy { it.startMs }
    }

    fun convertToWebVtt(rawBytes: ByteArray, fileName: String): String {
        val text = decodeBestEffortText(rawBytes)
        val cues = parseToCues(text, fileName)
        return cuesToWebVtt(cues, offsetMs = 0L)
    }

    fun shiftWebVtt(vttText: String, offsetMs: Long): String {
        val cues = parseSrtOrVtt(vttText.replace("\r\n", "\n").replace("\r", "\n"))
        return cuesToWebVtt(cues, offsetMs = offsetMs)
    }

    fun cuesToWebVtt(cues: List<SubtitleCue>, offsetMs: Long = 0L): String {
        val sb = StringBuilder(cues.size * 64 + 32)
        sb.append("WEBVTT\n\n")
        for (cue in cues) {
            val start = (cue.startMs + offsetMs).coerceAtLeast(0L)
            val end = (cue.endMs + offsetMs).coerceAtLeast(start + 100L)
            val cleanText = cue.text.trim()
            if (cleanText.isEmpty()) continue
            sb.append(formatVttTime(start))
                .append(" --> ")
                .append(formatVttTime(end))
                .append('\n')
                .append(cleanText)
                .append("\n\n")
        }
        return sb.toString()
    }

    private fun parseSrtOrVtt(text: String): List<SubtitleCue> {
        val lines = text.split('\n')
        val cues = ArrayList<SubtitleCue>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            val fullMatch = SRT_TIME_REGEX.find(line)
            val shortMatch = if (fullMatch == null) VTT_SHORT_TIME_REGEX.find(line) else null

            if (fullMatch != null || shortMatch != null) {
                val (startMs, endMs) = if (fullMatch != null) {
                    val g = fullMatch.groupValues
                    toMillis(g[1].toLong(), g[2].toLong(), g[3].toLong(), padMillis(g[4])) to
                        toMillis(g[5].toLong(), g[6].toLong(), g[7].toLong(), padMillis(g[8]))
                } else {
                    val g = shortMatch!!.groupValues
                    toMillis(0L, g[1].toLong(), g[2].toLong(), padMillis(g[3])) to
                        toMillis(0L, g[4].toLong(), g[5].toLong(), padMillis(g[6]))
                }

                i++
                val body = StringBuilder()
                while (i < lines.size && lines[i].isNotBlank()) {
                    if (body.isNotEmpty()) body.append('\n')
                    body.append(lines[i].trim())
                    i++
                }
                val cleaned = body.toString().replace(HTML_TAG_REGEX, "").trim()
                if (cleaned.isNotEmpty() && endMs > startMs) {
                    cues.add(SubtitleCue(startMs, endMs, cleaned))
                }
            } else {
                i++
            }
        }
        return cues
    }

    private fun parseAss(text: String): List<SubtitleCue> {
        val cues = ArrayList<SubtitleCue>()
        for (rawLine in text.split('\n')) {
            val line = rawLine.trim()
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val afterPrefix = line.substringAfter(':').trim()
            // Standard ASS Dialogue has 9 comma-separated fields before Text (10th field may contain commas)
            val fields = afterPrefix.split(',', limit = 10)
            if (fields.size < 10) continue
            val startMs = parseAssTimestamp(fields[1].trim()) ?: continue
            val endMs = parseAssTimestamp(fields[2].trim()) ?: continue
            val rawText = fields[9]
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ")
                .replace(ASS_TAG_REGEX, "")
                .trim()
            if (rawText.isNotEmpty() && endMs > startMs) {
                cues.add(SubtitleCue(startMs, endMs, rawText))
            }
        }
        return cues
    }

    private fun parseAssTimestamp(ts: String): Long? {
        // Format: H:MM:SS.cc (centiseconds)
        val parts = ts.split(':', '.')
        if (parts.size != 4) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val s = parts[2].toLongOrNull() ?: return null
        val cs = parts[3].padEnd(2, '0').take(2).toLongOrNull() ?: return null
        return ((h * 3600L + m * 60L + s) * 1000L) + (cs * 10L)
    }

    private fun padMillis(msStr: String): Long {
        return when (msStr.length) {
            1 -> msStr.toLong() * 100L
            2 -> msStr.toLong() * 10L
            else -> msStr.take(3).toLong()
        }
    }

    private fun toMillis(h: Long, m: Long, s: Long, ms: Long): Long {
        return ((h * 3600L + m * 60L + s) * 1000L) + ms
    }

    private fun formatVttTime(totalMs: Long): String {
        val safe = totalMs.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }
}
