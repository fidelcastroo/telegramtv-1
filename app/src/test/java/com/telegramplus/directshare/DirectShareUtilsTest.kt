package com.telegramplus.directshare

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DirectShareUtilsTest {

    @Test
    fun sanitizeFileNameForGithub_convertsTurkishCharsAndSpaces() {
        assertEquals(
            "Yeni-Guncelleme-Surumu.apk",
            DirectShareUtils.sanitizeFileNameForGithub("Yeni Güncelleme Sürümü.apk")
        )
        assertEquals(
            "Cay-Bahcesi-Ogretim-Seti-v2.zip",
            DirectShareUtils.sanitizeFileNameForGithub("Çay Bahçesi Öğretim Seti (v2).ZIP")
        )
        assertEquals(
            "Ornek-Dosya.mp4",
            DirectShareUtils.sanitizeFileNameForGithub("   Örnek   Dosya  .mp4")
        )
        assertEquals(
            "Isik-Sehir-1080p.mkv",
            DirectShareUtils.sanitizeFileNameForGithub("Işık Şehir 1080p!!.mkv")
        )
    }

    @Test
    fun formatRemainingCountdown_formatsHoursMinutesSeconds() {
        val twentyThreeHours59Mins = ((23L * 3600L) + (59L * 60L) + 12L) * 1000L
        val formatted = DirectShareUtils.formatRemainingCountdown(twentyThreeHours59Mins)
        assertTrue(formatted.contains("Kalan Süre: 23s 59dk 12sn"))
        assertTrue(formatted.contains("otomatik Private olur"))

        val expired = DirectShareUtils.formatRemainingCountdown(0L)
        assertTrue(expired.contains("Süre doldu"))
    }

    @Test
    fun isExpired_checks24HourBoundaryAccurately() {
        val shareTime = 1_000_000_000L
        assertFalse(DirectShareUtils.isExpired(0L, shareTime + DIRECT_SHARE_EXPIRY_MILLIS))
        assertFalse(DirectShareUtils.isExpired(shareTime, shareTime + DIRECT_SHARE_EXPIRY_MILLIS - 1L))
        assertTrue(DirectShareUtils.isExpired(shareTime, shareTime + DIRECT_SHARE_EXPIRY_MILLIS))
        assertTrue(DirectShareUtils.isExpired(shareTime, shareTime + DIRECT_SHARE_EXPIRY_MILLIS + 60_000L))
    }

    @Test
    fun autoExpireWorkflowYaml_hasHourlyCronWritePermissionsAndValidScript() {
        val yaml = DirectShareUtils.buildAutoExpireWorkflowYaml()
        assertTrue(yaml.contains("cron: '0 * * * *'"))
        assertTrue(yaml.contains("contents: write"))
        assertTrue(yaml.contains("deleteRelease"))
        assertTrue(yaml.contains("tags/"))
        assertFalse(yaml.contains("\${"))
    }

    @Test
    fun streamingUriRequestBody_isRetrySafeAndStreamsIdenticalBytesAcrossRetries() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val tempFile = File.createTempFile("direct_share_stream_test", ".bin", app.cacheDir)
        try {
            val payload = ByteArray(25_000) { idx -> (idx % 251).toByte() }
            tempFile.writeBytes(payload)

            val progressEvents = mutableListOf<Pair<Long, Long>>()
            val body = StreamingUriRequestBody(
                contentResolver = app.contentResolver,
                uri = Uri.fromFile(tempFile),
                mediaType = "application/octet-stream".toMediaType(),
                knownContentLength = payload.size.toLong(),
                onProgress = { sent, total -> progressEvents.add(sent to total) }
            )

            assertEquals(payload.size.toLong(), body.contentLength())
            assertFalse(body.isOneShot())

            val firstBuffer = Buffer()
            body.writeTo(firstBuffer)
            assertArrayEquals(payload, firstBuffer.readByteArray())

            // Must re-open a fresh stream on retry attempts
            val secondBuffer = Buffer()
            body.writeTo(secondBuffer)
            assertArrayEquals(payload, secondBuffer.readByteArray())

            assertTrue(progressEvents.isNotEmpty())
            assertEquals(payload.size.toLong(), progressEvents.last().first)
            assertEquals(payload.size.toLong(), progressEvents.last().second)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun githubClient_verifiesRepoVisibilityAndRetriesOnTransient404() = runBlocking {
        val getAttempts = AtomicInteger(0)
        val releaseAttempts = AtomicInteger(0)
        val uploadAttempts = AtomicInteger(0)
        val streamOpens = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/repos/testowner/tgtv-files/releases/99/assets") { exchange ->
            exchange.requestBody.readBytes()
            val attempt = uploadAttempts.incrementAndGet()
            val (code, json) = if (attempt == 1) {
                404 to """{"message":"Not Found"}"""
            } else {
                201 to """{"id":555,"name":"app.apk","size":11,"browser_download_url":"https://github.com/testowner/tgtv-files/releases/download/v1/app.apk"}"""
            }
            val bytes = json.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/repos/testowner/tgtv-files/releases") { exchange ->
            exchange.requestBody.readBytes()
            val attempt = releaseAttempts.incrementAndGet()
            val (code, json) = if (attempt == 1) {
                422 to """{"message":"Validation Failed"}"""
            } else {
                201 to """{"id":99,"tag_name":"v1","html_url":"https://github.com/testowner/tgtv-files/releases/tag/v1"}"""
            }
            val bytes = json.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/repos/testowner/tgtv-files") { exchange ->
            exchange.requestBody.readBytes()
            val (code, json) = if (exchange.requestMethod.equals("PATCH", ignoreCase = true)) {
                200 to """{"private":false}"""
            } else {
                val attempt = getAttempts.incrementAndGet()
                val isPrivate = attempt == 1 // simulate propagation delay on first GET
                200 to """{"private":$isPrivate}"""
            }
            val bytes = json.toByteArray()
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = GitHubReleaseApiClient(apiBaseUrl = baseUrl, uploadsBaseUrl = baseUrl)

            val visiblePrivate = client.setRepoVisibility("ghp_test", "testowner", "tgtv-files", isPrivate = false)
            assertFalse(visiblePrivate)
            assertEquals(2, getAttempts.get())

            val release = client.createRelease("ghp_test", "testowner", "tgtv-files", "v1", "app.apk")
            assertEquals(99L, release.releaseId)
            assertEquals(2, releaseAttempts.get())

            val payload = "hello world".toByteArray()
            val asset = client.uploadReleaseAssetFromSource(
                token = "ghp_test",
                owner = "testowner",
                repoName = "tgtv-files",
                releaseId = release.releaseId,
                safeFileName = "app.apk",
                knownFileSize = payload.size.toLong(),
                openInputStream = {
                    streamOpens.incrementAndGet()
                    ByteArrayInputStream(payload)
                },
                onProgress = { _, _ -> }
            )
            assertEquals(2, uploadAttempts.get())
            assertEquals(2, streamOpens.get())
            assertTrue(asset.downloadUrl.contains("app.apk"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun githubClient_cancelActiveUploadAbortsInFlightCall() = runBlocking {
        val uploadStarted = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/repos/testowner/tgtv-files/releases/77/assets") { exchange ->
            uploadStarted.countDown()
            val buf = ByteArray(1024)
            runCatching {
                while (exchange.requestBody.read(buf) != -1) {
                    Thread.sleep(25)
                }
            }
            val bytes = """{"id":1}""".toByteArray()
            runCatching {
                exchange.sendResponseHeaders(201, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = GitHubReleaseApiClient(apiBaseUrl = baseUrl, uploadsBaseUrl = baseUrl)

            val job = async(Dispatchers.IO) {
                client.uploadReleaseAssetFromSource(
                    token = "ghp_test",
                    owner = "testowner",
                    repoName = "tgtv-files",
                    releaseId = 77L,
                    safeFileName = "slow.apk",
                    knownFileSize = 64_000L,
                    openInputStream = {
                        object : java.io.InputStream() {
                            private var remaining = 64_000
                            override fun read(): Int = if (remaining-- > 0) 1 else -1
                            override fun read(b: ByteArray, off: Int, len: Int): Int {
                                if (remaining <= 0) return -1
                                Thread.sleep(30)
                                val n = minOf(len, 2048, remaining)
                                remaining -= n
                                return n
                            }
                        }
                    },
                    onProgress = { _, _ -> }
                )
            }

            assertTrue(uploadStarted.await(5, TimeUnit.SECONDS))
            delay(100)
            client.cancelActiveUpload()

            val result = runCatching { job.await() }
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is CancellationException)
        } finally {
            server.stop(0)
        }
    }
}
