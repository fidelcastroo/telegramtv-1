package com.telegramplus.data.repository

import androidx.compose.runtime.Immutable
import com.telegramplus.media.SubtitleConverter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.squareup.moshi.JsonReader
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

@Immutable
data class OnlineSubtitleResult(
    val id: String,
    val fileName: String,
    val languageName: String,
    val iso639: String,
    val format: String,
    val downloadCount: Int,
    val releaseName: String,
    val downloadUrl: String,
    val sourceLabel: String
)

// Real multi-source online subtitle searcher & downloader (OpenSubtitles REST + GZIP/ZIP auto-unpacker).
// Cleans release tags from filenames, searches strictly subtitle files (.srt/.vtt/.ass),
// downloads & converts them with automatic UTF-8 / Windows-1254 Turkish detection into clean WebVTT.
class OnlineSubtitleRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun searchSubtitles(
        rawQuery: String,
        preferredLanguageIso: String = "all" // "all" or any OpenSubtitles ISO639-2 code ("tur", "eng", "deu", ...)
    ): Result<List<OnlineSubtitleResult>> = withContext(Dispatchers.IO) {
        val cleanQuery = cleanMovieSearchQuery(rawQuery)
        if (cleanQuery.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Arama terimi boş olamaz"))
        }

        val url = buildOpenSubtitlesSearchUrl(cleanQuery, preferredLanguageIso)
        if (url.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Arama terimi boş olamaz"))
        }
        val request = Request.Builder()
            .url(url)
            .header("X-User-Agent", "VLSub 0.11.1")
            .header("Accept", "application/json")
            .get()
            .build()

        runCatching {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("Altyazı sunucusu yanıt vermedi (HTTP ${resp.code})")
                }
                val body = resp.body?.string().orEmpty().trim()
                if (body.isEmpty() || body == "[]") {
                    return@use emptyList()
                }
                parseOpenSubtitlesJson(body)
            }
        }
    }

    suspend fun downloadAndConvertToWebVtt(result: OnlineSubtitleResult): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(result.downloadUrl)
                    .header("User-Agent", "VLSub 0.11.1")
                    .get()
                    .build()

                val rawBytes = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("Altyazı indirilemedi (HTTP ${resp.code})")
                    }
                    resp.body?.bytes() ?: throw IOException("Boş altyazı yanıtı")
                }

                val unpacked = unpackCompressedSubtitleIfNeeded(rawBytes)
                val vtt = SubtitleConverter.convertToWebVtt(unpacked.bytes, unpacked.fileNameHint ?: result.fileName)
                if (SubtitleConverter.parseToCues(vtt, "sub.vtt").isEmpty()) {
                    throw IOException("İndirilen dosyada geçerli altyazı satırı bulunamadı")
                }
                vtt
            }
        }

    internal fun parseOpenSubtitlesJson(jsonString: String): List<OnlineSubtitleResult> {
        val out = ArrayList<OnlineSubtitleResult>()
        val buffer = Buffer().writeUtf8(jsonString)
        JsonReader.of(buffer).use { reader ->
            reader.isLenient = true
            if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) return emptyList()
            reader.beginArray()
            var idx = 0
            while (reader.hasNext()) {
                if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                    reader.skipValue()
                    idx++
                    continue
                }
                var format = "srt"
                var dlLink = ""
                var fileName = ""
                var langName = "Bilinmiyor"
                var iso = ""
                var dlCount = 0
                var movieRelease = ""
                var movieName = ""
                var subId = ""

                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "SubFormat" -> format = readScalarString(reader).lowercase(Locale.ROOT)
                        "SubDownloadLink" -> dlLink = readScalarString(reader).trim()
                        "SubFileName" -> fileName = readScalarString(reader)
                        "LanguageName" -> langName = readScalarString(reader).ifBlank { "Bilinmiyor" }
                        "ISO639" -> iso = readScalarString(reader)
                        "SubDownloadsCnt" -> dlCount = readScalarString(reader).toIntOrNull() ?: 0
                        "MovieReleaseName" -> movieRelease = readScalarString(reader)
                        "MovieName" -> movieName = readScalarString(reader)
                        "IDSubtitleFile" -> subId = readScalarString(reader)
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()

                if (format in setOf("srt", "vtt", "ass", "ssa", "sub") && dlLink.isNotBlank()) {
                    val effectiveName = fileName.ifBlank { "subtitle.$format" }
                    val effectiveRelease = movieRelease.ifBlank { movieName.ifBlank { effectiveName } }
                    val effectiveId = subId.ifBlank { "${idx}_${effectiveName.hashCode()}" }
                    out.add(
                        OnlineSubtitleResult(
                            id = effectiveId,
                            fileName = effectiveName,
                            languageName = langName,
                            iso639 = iso,
                            format = format.uppercase(Locale.ROOT),
                            downloadCount = dlCount,
                            releaseName = effectiveRelease,
                            downloadUrl = dlLink,
                            sourceLabel = "OpenSubtitles"
                        )
                    )
                }
                idx++
            }
            reader.endArray()
        }

        // Prioritize Turkish first, then English, then highest download count
        return out.sortedWith(
            compareByDescending<OnlineSubtitleResult> {
                it.iso639.equals("tr", true) || it.languageName.contains("Turkish", true)
            }.thenByDescending {
                it.iso639.equals("en", true) || it.languageName.contains("English", true)
            }.thenByDescending { it.downloadCount }
        )
    }

    private fun readScalarString(reader: JsonReader): String {
        return when (reader.peek()) {
            JsonReader.Token.STRING -> reader.nextString()
            JsonReader.Token.NUMBER -> reader.nextString()
            JsonReader.Token.BOOLEAN -> reader.nextBoolean().toString()
            JsonReader.Token.NULL -> {
                reader.nextNull<Any>()
                ""
            }
            else -> {
                reader.skipValue()
                ""
            }
        }
    }

    private data class UnpackedPayload(
        val bytes: ByteArray,
        val fileNameHint: String?
    )

    private fun unpackCompressedSubtitleIfNeeded(rawBytes: ByteArray): UnpackedPayload {
        if (rawBytes.size >= 2 &&
            rawBytes[0] == 0x1F.toByte() &&
            rawBytes[1] == 0x8B.toByte()
        ) {
            // GZIP stream (standard OpenSubtitles .srt.gz response)
            GZIPInputStream(ByteArrayInputStream(rawBytes)).use { gz ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val r = gz.read(buf)
                    if (r == -1) break
                    out.write(buf, 0, r)
                }
                return UnpackedPayload(out.toByteArray(), null)
            }
        }
        if (rawBytes.size >= 2 &&
            rawBytes[0] == 0x50.toByte() &&
            rawBytes[1] == 0x4B.toByte()
        ) {
            // ZIP archive: pick first .srt / .vtt / .ass / .ssa entry
            ZipInputStream(ByteArrayInputStream(rawBytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val lower = entry.name.lowercase(Locale.ROOT)
                    if (!entry.isDirectory &&
                        (lower.endsWith(".srt") || lower.endsWith(".vtt") || lower.endsWith(".ass") || lower.endsWith(".ssa"))
                    ) {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val r = zip.read(buf)
                            if (r == -1) break
                            out.write(buf, 0, r)
                        }
                        return UnpackedPayload(out.toByteArray(), entry.name)
                    }
                    entry = zip.nextEntry
                }
            }
        }
        return UnpackedPayload(rawBytes, null)
    }

    companion object {
        private val EXT_REGEX = Regex("""\.[a-zA-Z0-9]{2,4}$""")
        private val RELEASE_TAGS_REGEX = Regex(
            """\b(2160p|1080p|720p|480p|4k|uhd|hdr|bluray|bdrip|brrip|web[-.]?dl|webrip|hdrip|dvdrip|x264|x265|h\.?264|h\.?265|hevc|avc|aac|ac3|dts|ddp5\.?1|yify|yts|rarbg|etrg|turkish|dublaj|dual)\b""",
            RegexOption.IGNORE_CASE
        )

        fun buildOpenSubtitlesSearchUrl(
            rawQuery: String,
            preferredLanguageIso: String = "all"
        ): String {
            val cleanQuery = cleanMovieSearchQuery(rawQuery)
            if (cleanQuery.isBlank()) return ""
            val encodedQuery = URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "%20")
            val normalizedLang = preferredLanguageIso.trim().lowercase(Locale.ROOT)
            val langSegment = when {
                normalizedLang.isBlank() || normalizedLang == "all" -> "/sublanguageid-all"
                normalizedLang == "tr" -> "/sublanguageid-tur"
                normalizedLang == "en" -> "/sublanguageid-eng"
                else -> "/sublanguageid-$normalizedLang"
            }
            return "https://rest.opensubtitles.org/search/query-$encodedQuery$langSegment"
        }

        fun cleanMovieSearchQuery(rawTitle: String): String {
            return rawTitle
                .replace(EXT_REGEX, "")
                .replace('.', ' ')
                .replace('_', ' ')
                .replace('[', ' ')
                .replace(']', ' ')
                .replace('(', ' ')
                .replace(')', ' ')
                .replace(RELEASE_TAGS_REGEX, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }
    }
}
