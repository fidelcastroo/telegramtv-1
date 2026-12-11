package com.telegramplus

import androidx.media3.common.MimeTypes
import com.telegramplus.data.local.AppSettings
import com.telegramplus.data.local.AppThemeMode
import com.telegramplus.data.local.AudioEnhancementMode
import com.telegramplus.data.local.ConfigBackupSerializer
import com.telegramplus.data.local.CourseDao
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.data.local.CourseStatsEntity
import com.telegramplus.data.local.CourseStatsSummary
import com.telegramplus.data.local.DownloadMode
import com.telegramplus.data.local.LocalAuthCrypto
import com.telegramplus.data.local.OfflineVaultEntity
import com.telegramplus.data.local.TelegramAuthStep
import com.telegramplus.data.local.TelegramVfsChunkEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.VaultCipherHelper
import com.telegramplus.data.model.CloudMediaItem
import com.telegramplus.data.repository.CourseLessonInput
import com.telegramplus.data.repository.CourseRepository
import com.telegramplus.data.repository.MovieRepository
import com.telegramplus.data.repository.OnlineSubtitleRepository
import com.telegramplus.data.repository.TransferRepository
import com.telegramplus.media.CinematicSharpenEffect
import com.telegramplus.media.Media3PlayerFactory
import com.telegramplus.media.Mp4CoverInjector
import com.telegramplus.media.Mp4SoftSubMuxer
import com.telegramplus.media.SubtitleConverter
import com.telegramplus.media.VirtualEpisodeWindow
import com.telegramplus.proxy.LocalStreamProxyServer
import com.telegramplus.telegram.TdLibManager
import com.telegramplus.telegram.TelegramRangeMapper
import com.telegramplus.telegram.TelegramSessionState
import com.telegramplus.telegram.TelegramUploadEngine
import com.telegramplus.telegram.TelegramVfsIndexSerializer
import com.telegramplus.telegram.TelegriveHistoryParser
import com.telegramplus.telegram.TelegriveProtocol
import com.telegramplus.telegram.TelegriveQuotaCalculator
import com.telegramplus.telegram.TelegriveRecord
import com.telegramplus.util.MimeTypeResolver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

class TelegramTvUnitTest {

    @Test
    fun local_stream_proxy_parses_64bit_and_suffix_byte_ranges() {
        val fiveGb = 5_000_000_000L

        val openEnd = LocalStreamProxyServer.parseByteRange("bytes=4294967296-", fiveGb)
        assertNotNull(openEnd)
        assertEquals(4294967296L, openEnd!!.start)
        assertEquals(fiveGb - 1L, openEnd.end)
        assertTrue(openEnd.isPartial)

        val bounded = LocalStreamProxyServer.parseByteRange("bytes=1024-2047", fiveGb)
        assertNotNull(bounded)
        assertEquals(1024L, bounded!!.start)
        assertEquals(2047L, bounded.end)

        val suffix = LocalStreamProxyServer.parseByteRange("bytes=-512", fiveGb)
        assertNotNull(suffix)
        assertEquals(fiveGb - 512L, suffix!!.start)
        assertEquals(fiveGb - 1L, suffix.end)

        // Out-of-bounds must return null so proxy emits 416 Range Not Satisfiable
        assertNull(LocalStreamProxyServer.parseByteRange("bytes=5000000000-", fiveGb))
        assertNull(LocalStreamProxyServer.parseByteRange("bytes=200-100", fiveGb))
    }

    @Test
    fun subtitle_converter_handles_turkish_cp1254_ass_and_shift() {
        val cp1254 = java.nio.charset.Charset.forName("windows-1254")
        val srtBytes = "1\n00:00:01,500 --> 00:00:04,250\n<i>Merhaba Türkçe ğüşiöç</i>\n\n".toByteArray(cp1254)
        val vtt = SubtitleConverter.convertToWebVtt(srtBytes, "movie.srt")
        assertTrue(vtt.startsWith("WEBVTT"))
        assertTrue(vtt.contains("00:00:01.500 --> 00:00:04.250"))
        assertTrue(vtt.contains("Merhaba Türkçe ğüşiöç"))
        assertFalse(vtt.contains("<i>"))

        val shifted = SubtitleConverter.shiftWebVtt(vtt, 1000L)
        assertTrue(shifted.contains("00:00:02.500 --> 00:00:05.250"))

        val ass = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.00,0:00:12.50,Default,,0,0,0,,{\pos(100,200)}İlk satır\Nİkinci satır
        """.trimIndent()
        val assCues = SubtitleConverter.parseToCues(ass, "ep1.ass")
        assertEquals(1, assCues.size)
        assertEquals(10_000L, assCues[0].startMs)
        assertEquals(12_500L, assCues[0].endMs)
        assertEquals("İlk satır\nİkinci satır", assCues[0].text)
    }

    @Test
    fun mp4_cover_injector_and_soft_sub_muxer_preserve_structure_and_update_offsets() {
        val tempDir = kotlin.io.path.createTempDirectory("telegramtv_mp4_test").toFile()
        try {
            val inputMp4 = File(tempDir, "sample.mp4")
            val coveredMp4 = File(tempDir, "covered.mp4")
            val subbedMp4 = File(tempDir, "subbed.mp4")

            val origMdatData = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
            val mdatBox = Mp4CoverInjector.wrapBox("mdat", origMdatData)
            val ftypBox = Mp4CoverInjector.wrapBox("ftyp", "isom\u0000\u0000\u0002\u0000isom".toByteArray(Charsets.ISO_8859_1))

            fun buildSyntheticMp4(file: File) {
                val mvhdPayload = ByteArray(100)
                ByteBuffer.wrap(mvhdPayload).order(ByteOrder.BIG_ENDIAN).apply {
                    putInt(12, 1000)
                    putInt(16, 5000)
                    putInt(96, 2)
                }
                fun buildTrak(chunkOffset: Int): ByteArray {
                    val stcoPayload = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
                        .putInt(0)
                        .putInt(1)
                        .putInt(chunkOffset)
                        .array()
                    val stbl = Mp4CoverInjector.wrapBox("stbl", Mp4CoverInjector.wrapBox("stco", stcoPayload))
                    val minf = Mp4CoverInjector.wrapBox("minf", stbl)
                    val mdia = Mp4CoverInjector.wrapBox("mdia", minf)
                    return Mp4CoverInjector.wrapBox("trak", mdia)
                }
                val dummyMoov = Mp4CoverInjector.wrapBox("moov", Mp4CoverInjector.wrapBox("mvhd", mvhdPayload) + buildTrak(0))
                val realMdatDataOffset = ftypBox.size + dummyMoov.size + 8
                val realMoov = Mp4CoverInjector.wrapBox("moov", Mp4CoverInjector.wrapBox("mvhd", mvhdPayload) + buildTrak(realMdatDataOffset))
                file.writeBytes(ftypBox + realMoov + mdatBox)
            }

            buildSyntheticMp4(inputMp4)
            val fakeJpeg = ByteArray(32) { 0x5A }
            Mp4CoverInjector.injectCover(inputMp4, coveredMp4, fakeJpeg, isPng = false)

            assertTrue(coveredMp4.length() > inputMp4.length())
            FileChannel.open(coveredMp4.toPath(), StandardOpenOption.READ).use { ch ->
                val boxes = Mp4CoverInjector.parseTopLevelBoxes(ch, ch.size())
                assertEquals(listOf("ftyp", "moov", "mdat"), boxes.map { it.type })
                val moovBox = boxes[1]
                val moovPayload = Mp4CoverInjector.readExact(ch, moovBox.offset + moovBox.headerSize, (moovBox.size - moovBox.headerSize).toInt())
                assertTrue(String(moovPayload, Charsets.ISO_8859_1).contains("covr"))
            }

            val cues = SubtitleConverter.parseToCues("1\n00:00:00,500 --> 00:00:02,000\nTest\n", "sub.srt")
            Mp4SoftSubMuxer.muxSoftSubtitlesIntoMp4(inputMp4, subbedMp4, cues)
            FileChannel.open(subbedMp4.toPath(), StandardOpenOption.READ).use { ch ->
                val boxes = Mp4CoverInjector.parseTopLevelBoxes(ch, ch.size())
                assertEquals(listOf("ftyp", "mdat", "mdat", "moov"), boxes.map { it.type })
                val moovBox = boxes.last()
                val moovPayload = Mp4CoverInjector.readExact(ch, moovBox.offset + moovBox.headerSize, (moovBox.size - moovBox.headerSize).toInt())
                val str = String(moovPayload, Charsets.ISO_8859_1)
                assertTrue(str.contains("tx3g"))
                assertTrue(str.contains("sbtl"))
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun mime_type_resolver_overrides_broken_ts_and_generic_mimes() {
        assertEquals("video/mp2t", MimeTypeResolver.resolve("match_2hours.ts", "text/vnd.trolltech.linguist"))
        assertEquals("video/mp2t", MimeTypeResolver.resolve("CLIP.M2TS", "application/octet-stream"))
        assertEquals("video/x-matroska", MimeTypeResolver.resolve("movie.mkv", "application/octet-stream"))
        assertEquals("video/mp4", MimeTypeResolver.resolve("video.mp4", null))
        assertEquals(
            "application/vnd.android.package-archive",
            MimeTypeResolver.resolve("TelegramTV.apk", "application/octet-stream")
        )
        assertEquals("application/pdf", MimeTypeResolver.resolve("manual.pdf", ""))
        assertEquals("application/x-custom", MimeTypeResolver.resolve("data.xyz", "application/x-custom"))
        assertEquals("application/octet-stream", MimeTypeResolver.resolve("data.xyz", null))
    }

    @Test
    fun virtual_episode_slicer_handles_exact_and_remainder_segments() {
        val exact = MovieRepository.computeVirtualSlices(
            movieId = "m1",
            totalDurationMs = 100L * 60_000L,
            segmentMinutes = 20,
            movieTitle = "Örnek Film"
        )
        assertEquals(5, exact.size)
        assertEquals(0L, exact[0].startMs)
        assertEquals(20L * 60_000L, exact[0].endMs)
        assertEquals(80L * 60_000L, exact[4].startMs)
        assertEquals(100L * 60_000L, exact[4].endMs)
        assertEquals("Örnek Film", exact[0].title)
        assertEquals("Örnek Film", exact[4].title)

        val remainder = MovieRepository.computeVirtualSlices(
            movieId = "m2",
            totalDurationMs = 50L * 60_000L,
            segmentMinutes = 17
        )
        assertEquals(3, remainder.size)
        assertEquals(0L, remainder[0].startMs)
        assertEquals(17L * 60_000L, remainder[0].endMs)
        assertEquals(34L * 60_000L, remainder[2].startMs)
        assertEquals(50L * 60_000L, remainder[2].endMs)
        assertEquals("Film", remainder[2].title)
    }

    @Test
    fun online_subtitle_query_cleaner_and_parser_filter_only_subtitles() {
        val cleaned = OnlineSubtitleRepository.cleanMovieSearchQuery("Inception.2010.1080p.BluRay.x264-YTS.mkv")
        assertTrue(cleaned.contains("Inception"))
        assertFalse(cleaned.contains("1080p"))
        assertFalse(cleaned.contains("BluRay"))
        assertFalse(cleaned.contains("mkv"))

        val json = """
            [
              {"IDSubtitleFile":"1","SubFileName":"movie.en.srt","LanguageName":"English","ISO639":"en","SubFormat":"srt","SubDownloadsCnt":"5000","SubDownloadLink":"https://dl.opensubtitles.org/1.gz","MovieReleaseName":"Movie.1080p"},
              {"IDSubtitleFile":"2","SubFileName":"readme.txt","LanguageName":"Turkish","ISO639":"tr","SubFormat":"txt","SubDownloadsCnt":"9999","SubDownloadLink":"https://dl.opensubtitles.org/2.gz"},
              {"IDSubtitleFile":"3","SubFileName":"movie.tr.srt","LanguageName":"Turkish","ISO639":"tr","SubFormat":"srt","SubDownloadsCnt":"1200","SubDownloadLink":"https://dl.opensubtitles.org/3.gz","MovieReleaseName":"Movie.TR"}
            ]
        """.trimIndent()
        val parsed = OnlineSubtitleRepository().parseOpenSubtitlesJson(json)
        assertEquals(2, parsed.size)
        assertEquals("3", parsed[0].id)
        assertEquals("SRT", parsed[0].format)
    }

    @Test
    fun course_stats_summary_and_v405_defaults_work_accurately() {
        val summary = CourseStatsSummary(
            totalStudySeconds = 3665L,
            todayStudySeconds = 1200L,
            completedLessonsCount = 3,
            totalLessonsCount = 12,
            completedCoursesCount = 0,
            totalCoursesCount = 2
        )
        assertEquals(25, summary.overallProgressPercent)
        assertTrue(AppSettings().autoDeleteCompletedDownloads)

        val split120by25 = MovieRepository.computeVirtualSlices(
            movieId = "m120",
            totalDurationMs = 120L * 60_000L,
            segmentMinutes = 25,
            movieTitle = "Kurtlar Vadisi"
        )
        assertEquals(5, split120by25.size)
        assertEquals(25L * 60_000L, split120by25[0].endMs - split120by25[0].startMs)
        assertEquals(20L * 60_000L, split120by25[4].endMs - split120by25[4].startMs)
    }

    @Test
    fun online_subtitle_repository_defaults_to_all_languages_and_formats_url() {
        val allUrl = OnlineSubtitleRepository.buildOpenSubtitlesSearchUrl("Inception", "all")
        assertTrue(allUrl.endsWith("/sublanguageid-all"))
        assertFalse(allUrl.contains("/sublanguageid-tur"))

        val defaultUrl = OnlineSubtitleRepository.buildOpenSubtitlesSearchUrl("The Matrix")
        assertTrue(defaultUrl.endsWith("/sublanguageid-all"))

        val trUrl = OnlineSubtitleRepository.buildOpenSubtitlesSearchUrl("Inception", "tur")
        assertTrue(trUrl.endsWith("/sublanguageid-tur"))
    }

    @Test
    fun cinematic_sharpen_effect_is_always_active_without_becoming_noop() {
        val effect = CinematicSharpenEffect()
        assertFalse(effect.isNoOp(1920, 1080))
        assertFalse(effect.isNoOp(3840, 2160))
    }

    @Test
    fun course_repository_ignores_duplicate_study_seconds_for_completed_lesson() = runBlocking {
        val fakeDao = InMemoryCourseDao()
        val course = CourseEntity(id = "c1", title = "Kotlin Mastery")
        val incompleteLesson = CourseLessonEntity(
            id = "l1",
            courseId = "c1",
            title = "Ders 1",
            sourceType = "LOCAL",
            localUri = "content://test/1",
            sortOrder = 0,
            isCompleted = false
        )
        val completedLesson = CourseLessonEntity(
            id = "l2",
            courseId = "c1",
            title = "Ders 2",
            sourceType = "LOCAL",
            localUri = "content://test/2",
            sortOrder = 1,
            isCompleted = true
        )
        fakeDao.upsertCourse(course)
        fakeDao.upsertLessons(listOf(incompleteLesson, completedLesson))

        val repo = CourseRepository(fakeDao)

        repo.recordCourseStudySecondsForLesson("l2", 25L)
        assertEquals(0L, fakeDao.totalStudySeconds())

        repo.recordCourseStudySecondsForLesson("l1", 15L)
        assertEquals(15L, fakeDao.totalStudySeconds())

        val firstBanner = repo.markLessonCompleted("l1", true)
        assertNotNull(firstBanner)
        assertEquals(2, firstBanner!!.completedCount)
        assertTrue(firstBanner.courseJustCompleted)

        val secondBanner = repo.markLessonCompleted("l1", true)
        assertNull(secondBanner)

        repo.recordCourseStudySecondsForLesson("l1", 30L)
        assertEquals(15L, fakeDao.totalStudySeconds())
    }

    @Test
    fun virtual_episode_window_enforces_strict_duration_relative_position_and_seek_bounds() {
        val ep2 = VirtualEpisodeWindow(
            episodeId = "ep2",
            title = "2. Bölüm",
            startMs = 1_200_000L,
            endMs = 2_400_000L
        )
        val ep3 = VirtualEpisodeWindow(
            episodeId = "ep3",
            title = "3. Bölüm",
            startMs = 2_400_000L,
            endMs = 3_600_000L
        )

        assertEquals(1_200_000L, ep2.durationMs)
        assertEquals(1_200_000L, ep3.durationMs)

        assertEquals(0L, ep2.relativePositionMs(1_200_000L))
        assertEquals(0L, ep2.relativePositionMs(500_000L))
        assertEquals(300_000L, ep2.relativePositionMs(1_500_000L))
        assertEquals(1_200_000L, ep2.relativePositionMs(2_400_000L))
        assertEquals(1_200_000L, ep2.relativePositionMs(5_000_000L))

        assertEquals(1_200_000L, ep2.clampAbsoluteSeek(0L))
        assertEquals(2_400_000L, ep2.clampAbsoluteSeek(4_500_000L))
        assertEquals(1_800_000L, ep2.absoluteTargetFromFraction(0.5f))
        assertEquals(2_400_000L, ep2.absoluteTargetFromFraction(1.2f))

        assertFalse(ep2.isAtOrPastEnd(2_399_000L))
        assertTrue(ep2.isAtOrPastEnd(2_400_000L))
        assertTrue(ep2.isAtOrPastEnd(2_450_000L))

        assertEquals(2_400_000L, ep3.resolveInitialResumeMs(0L))
        assertEquals(2_400_000L, ep3.resolveInitialResumeMs(3_600_000L))
        assertEquals(2_700_000L, ep3.resolveInitialResumeMs(2_700_000L))
        assertEquals(0L, ep3.relativePositionMs(ep3.resolveInitialResumeMs(0L)))
    }

    @Test
    fun telegram_vfs_index_serializer_roundtrips_gzip_json_metadata() {
        val chunkSize = TelegriveProtocol.CHUNK_SIZE_BYTES
        val folder = TelegramVfsFileEntity(
            fileId = "folder_1",
            fileName = "Filmler",
            totalSize = 0L,
            mimeType = "inode/directory",
            folderPath = "/",
            parentFolderId = "root",
            channelId = 987654321L,
            isFolder = true,
            isStarred = true,
            firstMessageId = 104857600L
        )
        val bigMovie = TelegramVfsFileEntity(
            fileId = "movie_4k",
            fileName = "Avatar.4K.mkv",
            totalSize = 1_200_000_000L,
            mimeType = "video/x-matroska",
            folderPath = "/Filmler",
            parentFolderId = "folder_1",
            channelId = 987654321L,
            isChunked = true,
            chunkSize = chunkSize,
            isStarred = true,
            firstMessageId = 105906176L
        )
        val chunks = listOf(
            TelegramVfsChunkEntity(
                fileId = "movie_4k",
                partIndex = 0,
                messageId = 101,
                tdMessageId = 105906176L,
                tdFileId = 41,
                telegramFileId = "5551",
                accessHash = 111111L,
                fileReferenceBase64 = "AAEC",
                dcId = 2,
                partSize = chunkSize
            ),
            TelegramVfsChunkEntity(
                fileId = "movie_4k",
                partIndex = 1,
                messageId = 102,
                tdMessageId = 106954752L,
                tdFileId = 42,
                telegramFileId = "5552",
                accessHash = 222222L,
                fileReferenceBase64 = "BAUG",
                dcId = 2,
                partSize = chunkSize
            ),
            TelegramVfsChunkEntity(
                fileId = "movie_4k",
                partIndex = 2,
                messageId = 103,
                tdMessageId = 108003328L,
                tdFileId = 43,
                telegramFileId = "5553",
                accessHash = 333333L,
                fileReferenceBase64 = "BwgJ",
                dcId = 2,
                partSize = 1_200_000_000L - (chunkSize * 2L)
            )
        )

        val gzipBytes = TelegramVfsIndexSerializer.serializeGzip(987654321L, listOf(folder, bigMovie), chunks)
        assertEquals(0x1f, gzipBytes[0].toInt() and 0xFF)
        assertEquals(0x8b, gzipBytes[1].toInt() and 0xFF)

        val restored = TelegramVfsIndexSerializer.deserializeGzip(gzipBytes)
        assertEquals(987654321L, restored.channelId)
        assertEquals(2, restored.files.size)
        val restoredFolder = restored.files.first { it.fileId == "folder_1" }
        assertTrue(restoredFolder.isStarred)
        assertEquals(104857600L, restoredFolder.firstMessageId)

        val restoredMovie = restored.files.first { it.fileId == "movie_4k" }
        assertEquals("/Filmler", restoredMovie.folderPath)
        assertEquals("folder_1", restoredMovie.parentFolderId)
        assertTrue(restoredMovie.isChunked)
        assertTrue(restoredMovie.isStarred)
        assertEquals(105906176L, restoredMovie.firstMessageId)
        assertEquals(1_200_000_000L, restoredMovie.totalSize)
        assertEquals(3, restored.chunks.size)
        assertEquals(102, restored.chunks[1].messageId)
        assertEquals(106954752L, restored.chunks[1].tdMessageId)
        assertEquals(42, restored.chunks[1].tdFileId)
        assertEquals("/Filmler/Belgeseller", TelegramVfsIndexSerializer.childFolderPath("/Filmler", "Belgeseller"))
    }

    @Test
    fun telegrive_protocol_formats_and_parses_all_record_types_and_escapes_special_chars() {
        val trickyName = "Dune; Part=2 %100\nHDR.mkv"
        val escaped = TelegriveProtocol.escapeValue(trickyName)
        assertFalse(escaped.contains(';'))
        assertFalse(escaped.contains('='))
        assertFalse(escaped.contains('\n'))
        assertEquals(trickyName, TelegriveProtocol.unescapeValue(escaped))

        val rootText = TelegriveProtocol.buildDriveRootFormattedText(
            driveUuid = "uuid-drive-1",
            indexMessageId = 99999L,
            addedMs = 1700000000000L
        )
        assertTrue(rootText.entities.any { it.type is TdApi.TextEntityTypeBold })
        assertTrue(rootText.entities.any { it.type is TdApi.TextEntityTypeExpandableBlockQuote })
        val parsedRoot = TelegriveProtocol.parseRecord(rootText) as? TelegriveRecord.DriveRoot
        assertNotNull(parsedRoot)
        assertEquals("uuid-drive-1", parsedRoot!!.id)
        assertEquals(99999L, parsedRoot.indexMessageId)

        val folderText = TelegriveProtocol.buildFolderFormattedText(
            folderId = "fld-1",
            folderName = "4K Filmler",
            parentFolderId = "root",
            parentFolderName = "Ana Arşiv",
            addedMs = 1700000001000L,
            changedMs = 1700000002000L,
            isStarred = true,
            isDeleted = false
        )
        assertTrue(folderText.text.contains("#Ana_Arşiv"))
        assertTrue(folderText.text.contains("#starred"))
        assertTrue(folderText.entities.any { it.type is TdApi.TextEntityTypeHashtag })
        val parsedFolder = TelegriveProtocol.parseRecord(folderText) as? TelegriveRecord.Folder
        assertNotNull(parsedFolder)
        assertEquals("4K Filmler", parsedFolder!!.name)
        assertTrue(parsedFolder.isStarred)
        assertFalse(parsedFolder.isDeleted)

        val filePart1 = TelegriveProtocol.buildFilePart1FormattedText(
            fileId = "file-uuid-9",
            fileName = trickyName,
            folderId = "fld-1",
            folderName = "4K Filmler",
            mimeType = "video/x-matroska",
            totalSize = 10_737_418_240L,
            totalParts = 20,
            addedMs = 1700000003000L,
            changedMs = 1700000004000L,
            isStarred = true,
            isDeleted = true
        )
        val parsedFile1 = TelegriveProtocol.parseRecord(filePart1) as? TelegriveRecord.FilePart1
        assertNotNull(parsedFile1)
        assertEquals("file-uuid-9", parsedFile1!!.id)
        assertEquals(trickyName, parsedFile1.name)
        assertEquals("fld-1", parsedFile1.folderId)
        assertEquals(20, parsedFile1.parts)
        assertEquals(10_737_418_240L, parsedFile1.totalSize)
        assertTrue(parsedFile1.isStarred)
        assertTrue(parsedFile1.isDeleted)

        val partN = TelegriveProtocol.buildFilePartNFormattedText(
            fileName = trickyName,
            fileId = "file-uuid-9",
            partNo = 7,
            totalParts = 20,
            totalSize = 10_737_418_240L
        )
        val parsedPartN = TelegriveProtocol.parseRecord(partN) as? TelegriveRecord.FilePartN
        assertNotNull(parsedPartN)
        assertEquals("file-uuid-9", parsedPartN!!.fileId)
        assertEquals(7, parsedPartN.partNo)
        assertEquals(20, parsedPartN.totalParts)

        val idxText = TelegriveProtocol.buildIndexFormattedText(itemsCount = 42, updatedMs = 1700000005000L)
        val parsedIdx = TelegriveProtocol.parseRecord(idxText) as? TelegriveRecord.IndexBackup
        assertNotNull(parsedIdx)
        assertEquals(42, parsedIdx!!.itemsCount)
    }

    @Test
    fun telegram_range_mapper_maps_512mib_offsets_for_10gb_and_100gb_files() {
        assertEquals(536_870_912L, TelegramRangeMapper.CHUNK_SIZE_512_MIB)
        assertEquals(0 to 0L, TelegramRangeMapper.mapGlobalOffsetToPart(0L))
        assertEquals(0 to 536_870_911L, TelegramRangeMapper.mapGlobalOffsetToPart(536_870_911L))
        assertEquals(1 to 0L, TelegramRangeMapper.mapGlobalOffsetToPart(536_870_912L))

        val tenGiB = 10L * 1024L * 1024L * 1024L
        assertEquals(20 to 0L, TelegramRangeMapper.mapGlobalOffsetToPart(tenGiB))

        val fiftyGiBPlus = 50L * 1024L * 1024L * 1024L + 12345L
        assertEquals(100 to 12345L, TelegramRangeMapper.mapGlobalOffsetToPart(fiftyGiBPlus))

        val hundredGiBMinusOne = 100L * 1024L * 1024L * 1024L - 1L
        assertEquals(199 to 536_870_911L, TelegramRangeMapper.mapGlobalOffsetToPart(hundredGiBMinusOne))
    }

    @Test
    fun telegram_range_mapper_splits_cross_chunk_seeks_and_aligns_upload_get_file() {
        val partBytes = 1900L * 1024L * 1024L
        val remainder = 1_200_000_000L
        val chunks = listOf(
            TelegramVfsChunkEntity(fileId = "f1", partIndex = 0, messageId = 1, telegramFileId = "1", accessHash = 1L, fileReferenceBase64 = "", dcId = 2, partSize = partBytes),
            TelegramVfsChunkEntity(fileId = "f1", partIndex = 1, messageId = 2, telegramFileId = "2", accessHash = 2L, fileReferenceBase64 = "", dcId = 2, partSize = partBytes),
            TelegramVfsChunkEntity(fileId = "f1", partIndex = 2, messageId = 3, telegramFileId = "3", accessHash = 3L, fileReferenceBase64 = "", dcId = 2, partSize = remainder)
        )

        val boundaryStart = partBytes - 100L
        val boundaryEnd = partBytes + 199L
        val slices = TelegramRangeMapper.mapRangeToChunks(chunks, partBytes, boundaryStart, boundaryEnd)
        assertEquals(2, slices.size)
        assertEquals(0, slices[0].chunk.partIndex)
        assertEquals(partBytes - 100L, slices[0].offsetInChunk)
        assertEquals(100L, slices[0].bytesToRead)
        assertEquals(1, slices[1].chunk.partIndex)
        assertEquals(0L, slices[1].offsetInChunk)
        assertEquals(200L, slices[1].bytesToRead)

        val deepOffset = partBytes * 2L + 500_000_000L
        val deepSlices = TelegramRangeMapper.mapRangeToChunks(chunks, partBytes, deepOffset, deepOffset + 4095L)
        assertEquals(1, deepSlices.size)
        assertEquals(2, deepSlices[0].chunk.partIndex)
        assertEquals(500_000_000L, deepSlices[0].offsetInChunk)

        val aligned = TelegramRangeMapper.alignForUploadGetFile(offsetInChunk = 5000L, remainingInSlice = 10_000L)
        assertEquals(4096L, aligned.alignedOffset)
        assertEquals(0L, aligned.alignedOffset % 4096L)
        assertEquals(0L, aligned.alignedOffset % aligned.alignedLimit.toLong())
        assertEquals(904, aligned.skipLeadingBytes)
        assertTrue(aligned.takeBytes > 0)
    }

    @Test
    fun tdlib_authorization_state_maps_cleanly_to_telegram_session_state() {
        val settings = AppSettings(
            telegramApiId = 123456,
            telegramApiHash = "hash_abc",
            telegramPhoneNumber = "+905551112233",
            telegramAccountName = "Ali Yılmaz",
            telegramUserId = 99887766L,
            telegramUsername = "aliyilmaz"
        )

        val waitParams = TelegramSessionState.from(TdApi.AuthorizationStateWaitTdlibParameters(), settings)
        assertEquals(TelegramAuthStep.DISCONNECTED, waitParams.authStep)
        assertFalse(waitParams.isConnected)

        val waitPhone = TelegramSessionState.from(TdApi.AuthorizationStateWaitPhoneNumber(), settings)
        assertEquals(TelegramAuthStep.DISCONNECTED, waitPhone.authStep)
        assertFalse(waitPhone.isConnected)

        val waitCode = TelegramSessionState.from(TdApi.AuthorizationStateWaitCode(), settings)
        assertEquals(TelegramAuthStep.CODE_REQUIRED, waitCode.authStep)
        assertFalse(waitCode.isConnected)

        val waitPwd = TelegramSessionState.from(
            TdApi.AuthorizationStateWaitPassword("dogumyili", false, false, ""),
            settings
        )
        assertEquals(TelegramAuthStep.PASSWORD_REQUIRED, waitPwd.authStep)
        assertEquals("dogumyili", waitPwd.passwordHint)

        val ready = TelegramSessionState.from(TdApi.AuthorizationStateReady(), settings)
        assertEquals(TelegramAuthStep.CONNECTED, ready.authStep)
        assertTrue(ready.isConnected)
        assertEquals("Ali Yılmaz", ready.userDisplayName)
        assertEquals(99887766L, ready.userId)
        assertTrue(settings.isTelegramConnected)
    }

    @Test
    fun transfer_repository_skips_hidden_temp_and_blank_upload_names() {
        assertTrue(TransferRepository.shouldSkipUploadFileName(""))
        assertTrue(TransferRepository.shouldSkipUploadFileName("   "))
        assertTrue(TransferRepository.shouldSkipUploadFileName(".DS_Store"))
        assertTrue(TransferRepository.shouldSkipUploadFileName(".trashed-12345-video.mp4"))
        assertTrue(TransferRepository.shouldSkipUploadFileName("video.trashed-123.mp4"))
        assertTrue(TransferRepository.shouldSkipUploadFileName("~\$document.docx"))
        assertFalse(TransferRepository.shouldSkipUploadFileName("Ders_01_Giris.mp4"))
        assertFalse(TransferRepository.shouldSkipUploadFileName("Arşiv.zip"))
    }

    @Test
    fun telegram_upload_engine_builds_short_safe_slice_names() {
        val slice1 = TelegramUploadEngine.buildSafeSliceFileName("a1b2c3d4-e5f6-7890-abcd-ef1234567890", 1)
        val slice12 = TelegramUploadEngine.buildSafeSliceFileName("a1b2c3d4-e5f6-7890-abcd-ef1234567890", 12)
        assertEquals("chunk_a1b2c3d4_001.part", slice1)
        assertEquals("chunk_a1b2c3d4_012.part", slice12)
        assertTrue(slice1.matches(Regex("^[a-zA-Z0-9_.]+$")))
    }

    @Test
    fun course_repository_supports_telegram_source_lessons() = runBlocking {
        val fakeDao = InMemoryCourseDao()
        val repo = CourseRepository(fakeDao)
        val course = repo.createCourse(
            title = "TG TV+ Eğitimi",
            description = "Parçalı video kursu",
            accountEmail = null,
            coverUriOrUrl = null,
            initialLessons = listOf(
                CourseLessonInput(
                    title = "Bölüm 1",
                    sourceType = "TELEGRAM",
                    driveFileId = "vfs-uuid-123",
                    accountEmail = "telegram",
                    mimeType = "video/x-matroska"
                )
            )
        )
        val lessons = repo.getLessonsForCourse(course.id)
        assertEquals(1, lessons.size)
        assertEquals("TELEGRAM", lessons[0].sourceType)
        assertEquals("vfs-uuid-123", lessons[0].driveFileId)
    }

    @Test
    fun telegram_upload_engine_exponential_backoff_delays() {
        assertEquals(2_000L, TelegramUploadEngine.retryDelayMsForAttempt(1))
        assertEquals(4_000L, TelegramUploadEngine.retryDelayMsForAttempt(2))
        assertEquals(8_000L, TelegramUploadEngine.retryDelayMsForAttempt(3))
        assertEquals(15_000L, TelegramUploadEngine.retryDelayMsForAttempt(4))
        assertEquals(15_000L, TelegramUploadEngine.retryDelayMsForAttempt(10))
    }

    @Test
    fun telegrive_quota_calculator_deduplicates_and_excludes_trash_folders_and_index() {
        val oneGiB = 1_073_741_824L
        val entries = listOf(
            TelegramVfsFileEntity(fileId = "uuid-1", fileName = "Film.mkv", totalSize = oneGiB, mimeType = "video/x-matroska", folderPath = "/", parentFolderId = "root", channelId = 1L, isFolder = false, isDeleted = false),
            TelegramVfsFileEntity(fileId = "uuid-1", fileName = "Film.mkv", totalSize = oneGiB, mimeType = "video/x-matroska", folderPath = "/", parentFolderId = "root", channelId = 1L, isFolder = false, isDeleted = false),
            TelegramVfsFileEntity(fileId = "fld-1", fileName = "Filmler", totalSize = 999_999_999L, mimeType = "inode/directory", folderPath = "/", parentFolderId = "root", channelId = 1L, isFolder = true, isDeleted = false),
            TelegramVfsFileEntity(fileId = "uuid-trash", fileName = "Old.mp4", totalSize = 5_000_000_000L, mimeType = "video/mp4", folderPath = "/", parentFolderId = "root", channelId = 1L, isFolder = false, isDeleted = true),
            TelegramVfsFileEntity(fileId = "idx-1", fileName = TelegriveProtocol.INDEX_FILE_NAME, totalSize = 50_000L, mimeType = "application/gzip", folderPath = "/", parentFolderId = "root", channelId = 1L, isFolder = false, isDeleted = false),
            TelegramVfsFileEntity(fileId = "uuid-zero", fileName = "empty.bin", totalSize = 0L, mimeType = "application/octet-stream", folderPath = "/", parentFolderId = "root", channelId = 1L, isFolder = false, isDeleted = false)
        )
        assertEquals(oneGiB, TelegriveQuotaCalculator.computeActiveStoredBytes(entries))
    }

    @Test
    fun config_backup_serializer_roundtrips_telegram_and_app_settings() {
        val settings = AppSettings(
            themeMode = AppThemeMode.DYNAMIC,
            telegramApiId = 987654,
            telegramApiHash = "tg_hash_xyz",
            telegramPhoneNumber = "+905551234567",
            telegramAccountName = "Demo",
            telegramUserId = 11223344L,
            telegramChannelId = -100123456L,
            telegramRootMessageId = 55L,
            telegramIndexMessageId = 77L
        )

        val json = ConfigBackupSerializer.toJson(settings)
        val parsed = ConfigBackupSerializer.fromJson(json)
        assertNotNull(parsed)

        val restoredSettings = ConfigBackupSerializer.toAppSettings(parsed!!.settings)
        assertEquals(AppThemeMode.AMOLED, restoredSettings.themeMode)
        assertEquals(987654, restoredSettings.telegramApiId)
        assertEquals("tg_hash_xyz", restoredSettings.telegramApiHash)
        assertEquals("+905551234567", restoredSettings.telegramPhoneNumber)
        assertEquals("Demo", restoredSettings.telegramAccountName)
        assertEquals(11223344L, restoredSettings.telegramUserId)
        assertEquals(-100123456L, restoredSettings.telegramChannelId)
        assertEquals(55L, restoredSettings.telegramRootMessageId)
        assertEquals(77L, restoredSettings.telegramIndexMessageId)
    }

    @Test
    fun audio_enhancement_modes_contain_only_orta_and_dolby_atmos() {
        val modes = AudioEnhancementMode.entries
        assertEquals(2, modes.size)
        assertEquals("Orta", AudioEnhancementMode.MEDIUM.displayLabel)
        assertEquals("Dolby Atmos", AudioEnhancementMode.DOLBY_ATMOS.displayLabel)
    }

    @Test
    fun offline_vault_and_cloud_media_item_detect_audio_video_image_accurately() {
        val mp3Item = CloudMediaItem(id = "a1", name = "soundtrack.mp3", mimeType = "application/octet-stream")
        val flacItem = CloudMediaItem(id = "a2", name = "lossless.flac", mimeType = "audio/flac")
        val mkvItem = CloudMediaItem(id = "v1", name = "film.mkv", mimeType = "video/x-matroska")
        val jpgItem = CloudMediaItem(id = "i1", name = "cover.jpg", mimeType = "image/jpeg")

        assertTrue(mp3Item.isAudio)
        assertFalse(mp3Item.isVideo)
        assertTrue(flacItem.isAudio)
        assertTrue(mkvItem.isVideo)
        assertFalse(mkvItem.isAudio)
        assertTrue(jpgItem.isImage)

        val vaultAudio = OfflineVaultEntity(
            id = "v-aud",
            fileName = "podcast.m4a",
            mimeType = "audio/mp4",
            sizeBytes = 4_200_000L,
            localFilePath = "/tmp/v-aud.dtvault",
            sourceCloud = "TELEGRAM",
            sourceFileId = "a1"
        )
        assertTrue(vaultAudio.isAudio)
        assertFalse(vaultAudio.isVideo)
        assertFalse(vaultAudio.isImage)

        val vaultVideo = OfflineVaultEntity(
            id = "v-vid",
            fileName = "ders.mp4",
            mimeType = "video/mp4",
            sizeBytes = 50_000_000L,
            localFilePath = "/tmp/v-vid.dtvault",
            sourceCloud = "TELEGRAM",
            sourceFileId = "v1"
        )
        assertTrue(vaultVideo.isVideo)
        assertFalse(vaultVideo.isAudio)
    }

    @Test
    fun config_backup_preserves_audio_mode_and_download_titles() {
        val originalSettings = AppSettings(
            audioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS,
            subtitleFontSizeScale = 1.25f,
            http1TurboMode = false
        )
        val json = ConfigBackupSerializer.toJson(originalSettings)
        val payload = ConfigBackupSerializer.fromJson(json)
        assertNotNull(payload)
        val decodedSettings = ConfigBackupSerializer.toAppSettings(payload!!.settings)

        assertEquals(AudioEnhancementMode.DOLBY_ATMOS, decodedSettings.audioEnhancementMode)
        assertEquals(1.25f, decodedSettings.subtitleFontSizeScale, 0.001f)
        assertFalse(decodedSettings.http1TurboMode)
        assertEquals("Cihaza İndir", DownloadMode.DEVICE_PUBLIC.title)
        assertEquals("Telegram TV Uygulamasında Çevrimdışı Yap", DownloadMode.APP_OFFLINE_VAULT.title)
    }

    @Test
    fun media3_player_factory_infers_safe_mime_types_and_detects_local_proxy_urls() {
        assertEquals(MimeTypes.VIDEO_MATROSKA, Media3PlayerFactory.inferSafeMimeType("Film.4K.mkv", "application/octet-stream"))
        assertEquals(MimeTypes.VIDEO_MP4, Media3PlayerFactory.inferSafeMimeType("ders1.mp4", null))
        assertEquals(MimeTypes.VIDEO_MP2T, Media3PlayerFactory.inferSafeMimeType("yayin.ts", "text/vnd.trolltech.linguist"))
        assertEquals(MimeTypes.VIDEO_WEBM, Media3PlayerFactory.inferSafeMimeType("clip.webm", null))
        assertEquals(MimeTypes.AUDIO_WEBM, Media3PlayerFactory.inferSafeMimeType("podcast.webm", "audio/webm"))
        assertEquals(MimeTypes.AUDIO_MPEG, Media3PlayerFactory.inferSafeMimeType("track.mp3", null))
        assertEquals(MimeTypes.AUDIO_MP4, Media3PlayerFactory.inferSafeMimeType("lesson.m4a", null))
        assertEquals(MimeTypes.AUDIO_AAC, Media3PlayerFactory.inferSafeMimeType("voice.aac", null))
        assertEquals(MimeTypes.AUDIO_FLAC, Media3PlayerFactory.inferSafeMimeType("master.flac", null))
        assertEquals(MimeTypes.AUDIO_OPUS, Media3PlayerFactory.inferSafeMimeType("note.opus", null))
        assertEquals(MimeTypes.AUDIO_OGG, Media3PlayerFactory.inferSafeMimeType("lecture.ogg", null))
        assertEquals(MimeTypes.AUDIO_WAV, Media3PlayerFactory.inferSafeMimeType("sound.wav", null))
        assertEquals(MimeTypes.AUDIO_AMR, Media3PlayerFactory.inferSafeMimeType("memo.amr", null))
        assertEquals(MimeTypes.AUDIO_MATROSKA, Media3PlayerFactory.inferSafeMimeType("track.mka", null))
        assertNull(Media3PlayerFactory.inferSafeMimeType("iphone_clip.mov", "video/quicktime"))

        assertTrue(Media3PlayerFactory.isLocalStreamProxyUrl("http://127.0.0.1:41234/stream?id=abc&token=xyz"))
        assertTrue(Media3PlayerFactory.isLocalStreamProxyUrl("http://localhost:8080/stream"))
        assertFalse(Media3PlayerFactory.isLocalStreamProxyUrl("https://example.com/stream/123"))

        assertTrue(Media3PlayerFactory.isLocalFileOrContentUri("/data/user/0/com.telegramplus/cache/vid.mp4"))
        assertTrue(Media3PlayerFactory.isLocalFileOrContentUri("file:///storage/emulated/0/video.mp4"))
        assertTrue(Media3PlayerFactory.isLocalFileOrContentUri("content://media/external/video/media/42"))
        assertEquals(3, Media3PlayerFactory.MAX_AUTO_RECOVER_ATTEMPTS)
    }

    @Test
    fun media_type_detector_and_mime_resolver_classify_all_audio_and_video_formats() {
        val audioSamples = listOf(
            "a.mp3", "b.m4a", "c.aac", "d.flac", "e.ogg", "f.oga", "g.opus",
            "h.wav", "i.wma", "j.alac", "k.amr", "l.aiff", "m.aif", "n.mka",
            "o.ac3", "p.eac3", "q.dts", "r.wv", "s.ape", "t.mid", "u.midi"
        )
        audioSamples.forEach { fileName ->
            assertEquals(
                "Expected AUDIO for $fileName",
                com.telegramplus.util.DetectedMediaKind.AUDIO,
                com.telegramplus.util.MediaTypeDetector.detect(fileName = fileName, mimeType = "application/octet-stream")
            )
            assertTrue(
                "Expected audio/* MIME for $fileName",
                MimeTypeResolver.resolve(fileName, null).startsWith("audio/")
            )
        }

        assertEquals(
            com.telegramplus.util.DetectedMediaKind.AUDIO,
            com.telegramplus.util.MediaTypeDetector.detect(fileName = "voice_note.webm", mimeType = "audio/webm")
        )
        assertEquals(
            com.telegramplus.util.DetectedMediaKind.VIDEO,
            com.telegramplus.util.MediaTypeDetector.detect(fileName = "lecture.webm", mimeType = "video/webm")
        )
        assertEquals(
            com.telegramplus.util.DetectedMediaKind.VIDEO,
            com.telegramplus.util.MediaTypeDetector.detect(fileName = "movie.mkv", mimeType = null)
        )
    }

    @Test
    fun local_auth_crypto_validates_emails_and_hashes_deterministically() {
        assertTrue(LocalAuthCrypto.isValidEmail("user@example.com"))
        assertTrue(LocalAuthCrypto.isValidEmail("  Test.User+tv@gmail.com  "))
        assertFalse(LocalAuthCrypto.isValidEmail(""))
        assertFalse(LocalAuthCrypto.isValidEmail("invalid-email"))
        assertFalse(LocalAuthCrypto.isValidEmail("user@nodot"))

        val uidA = LocalAuthCrypto.deterministicUid("User@Example.com")
        val uidB = LocalAuthCrypto.deterministicUid("  user@example.com ")
        assertEquals(uidA, uidB)
        assertTrue(uidA.startsWith("local_"))

        val hash1 = LocalAuthCrypto.hashPassword("User@Example.com", "secret123")
        val hash2 = LocalAuthCrypto.hashPassword("user@example.com", "secret123")
        val hash3 = LocalAuthCrypto.hashPassword("user@example.com", "wrong123")
        assertEquals(hash1, hash2)
        assertFalse(hash1 == hash3)
    }

    @Test
    fun telegrive_history_parser_indexes_videos_audios_documents_and_folders_without_duplicates() {
        val channelId = -1003520912414L
        fun makeTdFile(id: Int, size: Long, remoteId: String): TdApi.File {
            return TdApi.File(
                id,
                size,
                size,
                TdApi.LocalFile(),
                TdApi.RemoteFile(remoteId, "uniq_$remoteId", false, true, size)
            )
        }

        fun makeMsg(id: Long, dateSec: Int, content: TdApi.MessageContent): TdApi.Message {
            return TdApi.Message().apply {
                this.id = id
                this.chatId = channelId
                this.date = dateSec
                this.content = content
            }
        }

        val rootMsg = makeMsg(
            id = 100L,
            dateSec = 1700000000,
            content = TdApi.MessageText(
                TelegriveProtocol.buildDriveRootFormattedText("drv-1", 101L, 1700000000000L),
                null,
                null
            )
        )
        val indexDocMsg = makeMsg(
            id = 101L,
            dateSec = 1700000001,
            content = TdApi.MessageDocument(
                TdApi.Document(
                    TelegriveProtocol.INDEX_FILE_NAME,
                    "application/gzip",
                    null,
                    null,
                    makeTdFile(10, 128L, "rem_idx")
                ),
                TelegriveProtocol.buildIndexFormattedText(0, 1700000001000L)
            )
        )
        val folderMsg = makeMsg(
            id = 102L,
            dateSec = 1700000002,
            content = TdApi.MessageText(
                TdApi.FormattedText("filmler", emptyArray()),
                null,
                null
            )
        )
        val videoMsg = makeMsg(
            id = 103L,
            dateSec = 1700000003,
            content = TdApi.MessageVideo(
                TdApi.Video(120, 1920, 1080, "Inception.mkv", "video/x-matroska", false, true, null, null, makeTdFile(21, 1_500_000_000L, "rem_vid1")),
                emptyArray(),
                emptyArray(),
                null,
                0,
                TdApi.FormattedText("Harika film #filmler", arrayOf(TdApi.TextEntity(12, 8, TdApi.TextEntityTypeHashtag()))),
                false,
                false,
                false
            )
        )
        val audioMsg = makeMsg(
            id = 104L,
            dateSec = 1700000004,
            content = TdApi.MessageAudio(
                TdApi.Audio(240, "Time", "Hans Zimmer", "Time.mp3", "audio/mpeg", null, null, emptyArray(), makeTdFile(22, 10_000_000L, "rem_aud1")),
                TdApi.FormattedText("klasör: müzikler", emptyArray())
            )
        )
        val docMsg = makeMsg(
            id = 105L,
            dateSec = 1700000005,
            content = TdApi.MessageDocument(
                TdApi.Document("Notlar.pdf", "application/pdf", null, null, makeTdFile(23, 2_500_000L, "rem_doc1")),
                TdApi.FormattedText("", emptyArray())
            )
        )
        val duplicateTdFileVideo = makeMsg(
            id = 106L,
            dateSec = 1700000006,
            content = TdApi.MessageVideo(
                TdApi.Video(120, 1920, 1080, "Inception.mkv", "video/x-matroska", false, true, null, null, makeTdFile(21, 1_500_000_000L, "rem_vid1")),
                emptyArray(),
                emptyArray(),
                null,
                0,
                TdApi.FormattedText("#filmler", emptyArray()),
                false,
                false,
                false
            )
        )

        val messages = listOf(rootMsg, indexDocMsg, folderMsg, videoMsg, audioMsg, docMsg, videoMsg, duplicateTdFileVideo)
        val result = TelegriveHistoryParser.reconcileChannelMessages(channelId = channelId, messages = messages)

        assertEquals(5, result.activeItemCount)
        assertEquals(5, result.files.size)
        assertEquals(2, result.files.count { it.isFolder })
        assertEquals(3, result.files.count { !it.isFolder })
        assertEquals(1_500_000_000L + 10_000_000L + 2_500_000L, result.totalStoredBytes)

        val filmlerFolder = result.files.first { it.isFolder && it.fileName == "filmler" }
        val videoEntity = result.files.first { it.fileName == "Inception.mkv" }
        assertEquals("/filmler", videoEntity.folderPath)
        assertEquals(filmlerFolder.fileId, videoEntity.parentFolderId)

        val audioEntity = result.files.first { it.fileName == "Time.mp3" }
        assertEquals("/müzikler", audioEntity.folderPath)

        val docEntity = result.files.first { it.fileName == "Notlar.pdf" }
        assertEquals("/", docEntity.folderPath)

        val resynced = TelegriveHistoryParser.reconcileChannelMessages(
            channelId = channelId,
            messages = messages,
            seedFiles = result.files,
            seedChunks = result.chunks
        )
        assertEquals(5, resynced.activeItemCount)
        assertEquals(result.totalStoredBytes, resynced.totalStoredBytes)
        assertEquals(3, resynced.chunks.size)

        assertEquals(21, TdLibManager.extractMediaFile(videoMsg)?.id)
        assertEquals(22, TdLibManager.extractMediaFile(audioMsg)?.id)
        assertEquals(23, TdLibManager.extractMediaFile(docMsg)?.id)
        assertTrue(TdLibManager.extractFormattedText(videoMsg)?.text?.contains("#filmler") == true)
    }

    @Test
    fun vault_cipher_helper_encrypts_and_decrypts_random_access_offsets() {
        val key = ByteArray(16) { (it * 13 + 7).toByte() }
        val vaultId = "vault-test-123"
        val plaintext = ByteArray(4096) { ((it * 31) xor (it shr 3)).toByte() }

        val counter0 = VaultCipherHelper.deriveInitialCounter(vaultId)
        val otherCounter = VaultCipherHelper.deriveInitialCounter("vault-test-456")
        assertEquals(16, counter0.size)
        assertFalse(counter0.contentEquals(otherCounter))

        val rolloverBase = ByteArray(16) { if (it == 15) 0xFF.toByte() else 0 }
        val rolled = VaultCipherHelper.counterForBlock(rolloverBase, 2L)
        assertEquals(0x01.toByte(), rolled[14])
        assertEquals(0x01.toByte(), rolled[15])

        val baos = ByteArrayOutputStream()
        VaultCipherHelper.encryptingOutputStream(baos, key, vaultId).use { out ->
            out.write(plaintext, 0, 500)
            out.write(plaintext, 500, plaintext.size - 500)
        }
        val ciphertext = baos.toByteArray()
        assertEquals(plaintext.size, ciphertext.size)
        assertFalse(ciphertext.contentEquals(plaintext))

        val testOffsets = listOf(0, 15, 16, 17, 1029, 2048, 3500)
        for (offset in testOffsets) {
            val sliceLen = minOf(513, plaintext.size - offset)
            val decrypted = VaultCipherHelper.transformSliceAtOffset(
                keyBytes = key,
                vaultId = vaultId,
                fileOffset = offset.toLong(),
                input = ciphertext,
                inputOffset = offset,
                length = sliceLen
            )
            val expected = plaintext.copyOfRange(offset, offset + sliceLen)
            assertArrayEquals("Mismatch at offset $offset", expected, decrypted)
        }
    }

    @Test
    fun buffer_timeout_and_hardware_hdr_profile_match_specs() {
        assertEquals(40_000L, Media3PlayerFactory.BUFFER_STALL_TIMEOUT_MS)
        assertEquals("TG TV+", TelegriveProtocol.CHANNEL_TITLE)
        assertEquals("TG TV+ details", TelegriveProtocol.DETAILS_HEADER)
        assertEquals(AudioEnhancementMode.DOLBY_ATMOS, AppSettings().audioEnhancementMode)
        val hdrProfile = com.telegramplus.media.HardwareVideoProfile(
            maxWidth = 3840,
            maxHeight = 2160,
            maxFps = 60,
            supportsHdr10Plus = true
        )
        assertTrue(hdrProfile.supportsHdr)
        assertFalse(com.telegramplus.media.HardwareVideoProfile().supportsHdr)
    }
}

private class InMemoryCourseDao : CourseDao {
    private val coursesFlow = MutableStateFlow<List<CourseEntity>>(emptyList())
    private val lessonsFlow = MutableStateFlow<List<CourseLessonEntity>>(emptyList())
    private val statsFlow = MutableStateFlow<List<CourseStatsEntity>>(emptyList())

    fun totalStudySeconds(): Long = statsFlow.value.sumOf { it.studySeconds }

    override fun observeAllCourses(): Flow<List<CourseEntity>> = coursesFlow
    override suspend fun getAllCourses(): List<CourseEntity> = coursesFlow.value
    override fun observeCourse(courseId: String): Flow<CourseEntity?> =
        coursesFlow.map { list -> list.firstOrNull { it.id == courseId } }

    override suspend fun getCourseById(courseId: String): CourseEntity? =
        coursesFlow.value.firstOrNull { it.id == courseId }

    override suspend fun upsertCourse(course: CourseEntity) {
        coursesFlow.value = coursesFlow.value.filterNot { it.id == course.id } + course
    }

    override suspend fun upsertCourses(courses: List<CourseEntity>) {
        val ids = courses.map { it.id }.toSet()
        coursesFlow.value = coursesFlow.value.filterNot { it.id in ids } + courses
    }

    override suspend fun updateCourseMeta(courseId: String, title: String, description: String, updatedAt: Long) {
        coursesFlow.value = coursesFlow.value.map {
            if (it.id == courseId) it.copy(title = title, description = description, updatedAt = updatedAt) else it
        }
    }

    override suspend fun updateCourseDetails(courseId: String, title: String, description: String, coverUriOrUrl: String?, updatedAt: Long) {
        coursesFlow.value = coursesFlow.value.map {
            if (it.id == courseId) it.copy(title = title, description = description, coverUriOrUrl = coverUriOrUrl, updatedAt = updatedAt) else it
        }
    }

    override suspend fun updateCourseCover(courseId: String, coverUriOrUrl: String?, updatedAt: Long) {
        coursesFlow.value = coursesFlow.value.map {
            if (it.id == courseId) it.copy(coverUriOrUrl = coverUriOrUrl, updatedAt = updatedAt) else it
        }
    }

    override suspend fun setCourseCompleted(courseId: String, completed: Boolean, updatedAt: Long) {
        coursesFlow.value = coursesFlow.value.map {
            if (it.id == courseId) it.copy(isCompleted = completed, updatedAt = updatedAt) else it
        }
    }

    override suspend fun deleteCourseById(courseId: String) {
        coursesFlow.value = coursesFlow.value.filterNot { it.id == courseId }
    }

    override fun observeAllLessons(): Flow<List<CourseLessonEntity>> = lessonsFlow
    override suspend fun getAllLessons(): List<CourseLessonEntity> = lessonsFlow.value
    override fun observeLessonsForCourse(courseId: String): Flow<List<CourseLessonEntity>> =
        lessonsFlow.map { list -> list.filter { it.courseId == courseId }.sortedBy { it.sortOrder } }

    override suspend fun getLessonsForCourse(courseId: String): List<CourseLessonEntity> =
        lessonsFlow.value.filter { it.courseId == courseId }.sortedBy { it.sortOrder }

    override suspend fun getLessonById(lessonId: String): CourseLessonEntity? =
        lessonsFlow.value.firstOrNull { it.id == lessonId }

    override suspend fun upsertLesson(lesson: CourseLessonEntity) {
        lessonsFlow.value = lessonsFlow.value.filterNot { it.id == lesson.id } + lesson
    }

    override suspend fun upsertLessons(lessons: List<CourseLessonEntity>) {
        val ids = lessons.map { it.id }.toSet()
        lessonsFlow.value = lessonsFlow.value.filterNot { it.id in ids } + lessons
    }

    override suspend fun renameLesson(lessonId: String, title: String) {
        lessonsFlow.value = lessonsFlow.value.map { if (it.id == lessonId) it.copy(title = title) else it }
    }

    override suspend fun updateLessonProgress(lessonId: String, positionMs: Long, durationMs: Long) {
        lessonsFlow.value = lessonsFlow.value.map {
            if (it.id == lessonId) it.copy(
                lastPositionMs = positionMs,
                durationMs = if (durationMs > 0L) durationMs else it.durationMs
            ) else it
        }
    }

    override suspend fun setLessonCompleted(lessonId: String, completed: Boolean, completedAt: Long?) {
        lessonsFlow.value = lessonsFlow.value.map {
            if (it.id == lessonId) it.copy(isCompleted = completed, completedAt = completedAt) else it
        }
    }

    override suspend fun updateLessonOrder(lessonId: String, sortOrder: Int) {
        lessonsFlow.value = lessonsFlow.value.map { if (it.id == lessonId) it.copy(sortOrder = sortOrder) else it }
    }

    override suspend fun deleteLessonById(lessonId: String) {
        lessonsFlow.value = lessonsFlow.value.filterNot { it.id == lessonId }
    }

    override suspend fun deleteLessonsForCourse(courseId: String) {
        lessonsFlow.value = lessonsFlow.value.filterNot { it.courseId == courseId }
    }

    override fun observeAllStats(): Flow<List<CourseStatsEntity>> = statsFlow
    override suspend fun getAllStats(): List<CourseStatsEntity> = statsFlow.value
    override suspend fun getStatsForDate(dateKey: String): CourseStatsEntity? =
        statsFlow.value.firstOrNull { it.dateKey == dateKey }

    override suspend fun upsertStats(stats: CourseStatsEntity) {
        statsFlow.value = statsFlow.value.filterNot { it.dateKey == stats.dateKey } + stats
    }

    override suspend fun upsertStatsAll(stats: List<CourseStatsEntity>) {
        val keys = stats.map { it.dateKey }.toSet()
        statsFlow.value = statsFlow.value.filterNot { it.dateKey in keys } + stats
    }
}
