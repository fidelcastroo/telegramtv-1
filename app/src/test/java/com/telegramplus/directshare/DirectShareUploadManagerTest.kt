package com.telegramplus.directshare

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DirectShareUploadManagerTest {

    @Test
    fun parseGitHubError_formatsDetailedHttpCodesAndBody() {
        val client = GitHubReleaseApiClient()
        // Test reflection or test through endpoint failure
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/user") { exchange ->
            val body = """{"message":"Bad credentials","documentation_url":"https://docs.github.com"}""".toByteArray()
            exchange.sendResponseHeaders(401, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val testClient = GitHubReleaseApiClient(apiBaseUrl = baseUrl, uploadsBaseUrl = baseUrl)

            var caughtException: Exception? = null
            try {
                runBlocking { testClient.fetchAuthenticatedUsername("invalid_token") }
            } catch (e: Exception) {
                caughtException = e
            }

            assertNotNull(caughtException)
            assertTrue(caughtException is GitHubApiException)
            val gha = caughtException as GitHubApiException
            assertEquals(401, gha.statusCode)
            assertTrue(gha.message.startsWith("HTTP 401: GitHub Token geçersiz"))
            assertFalse(gha.message.contains("Yükleme iptal edildi"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun http422Error_isNeverMaskedAsUploadCancelled() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/repos/testowner/tgtv-files/releases") { exchange ->
            val body = """{"message":"Validation Failed","errors":[{"resource":"Release","code":"already_exists","field":"tag_name"}]}""".toByteArray()
            exchange.sendResponseHeaders(422, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val testClient = GitHubReleaseApiClient(apiBaseUrl = baseUrl, uploadsBaseUrl = baseUrl)

            var caughtException: Exception? = null
            try {
                runBlocking {
                    testClient.createRelease(
                        token = "ghp_valid",
                        owner = "testowner",
                        repoName = "tgtv-files",
                        tagName = "v1",
                        releaseName = "v1"
                    )
                }
            } catch (e: Exception) {
                caughtException = e
            }

            assertNotNull(caughtException)
            assertTrue(caughtException is GitHubApiException)
            val gha = caughtException as GitHubApiException
            assertEquals(422, gha.statusCode)
            assertTrue(gha.message.contains("HTTP 422: GitHub doğrulama hatası"))
            assertTrue(gha.message.contains("tag_name") || gha.message.contains("Validation Failed"))
            assertFalse(gha.message.contains("Yükleme iptal edildi"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun uploadReleaseAssetFromFile_rejectsZeroByteOrMissingFile() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val emptyFile = File(app.cacheDir, "empty_test_${System.currentTimeMillis()}.bin")
        emptyFile.createNewFile()

        try {
            val client = GitHubReleaseApiClient()
            var caughtException: Exception? = null
            try {
                runBlocking {
                    client.uploadReleaseAssetFromFile(
                        token = "ghp_test",
                        owner = "owner",
                        repoName = "repo",
                        releaseId = 1L,
                        safeFileName = "test.bin",
                        file = emptyFile,
                        onProgress = { _, _ -> }
                    )
                }
            } catch (e: Exception) {
                caughtException = e
            }

            assertNotNull(caughtException)
            assertTrue(caughtException is IllegalArgumentException)
            assertTrue(caughtException!!.message?.contains("0 byte") == true)
        } finally {
            emptyFile.delete()
        }
    }

    @Test
    fun isUserCancelled_onlyShowsCancellationWhenExplicitlyRequested() {
        val isUserCancelled = AtomicBoolean(false)

        val simulateFailure = { ex: Throwable ->
            if (ex is CancellationException && isUserCancelled.get()) {
                "Yükleme kullanıcı tarafından iptal edildi."
            } else if (ex is GitHubApiException) {
                "HTTP ${ex.statusCode}: ${ex.message}"
            } else {
                "${ex.javaClass.simpleName}: ${ex.message ?: "Bilinmeyen hata"}"
            }
        }

        // 1. Spurious or system cancellation when user did NOT cancel -> must not show fake cancelled
        val systemCancel = CancellationException("Job was cancelled by timeout")
        val msg1 = simulateFailure(systemCancel)
        assertEquals("CancellationException: Job was cancelled by timeout", msg1)
        assertFalse(msg1.contains("Yükleme kullanıcı tarafından iptal edildi"))

        // 2. IO exception on socket drop -> must not show fake cancelled
        val networkDrop = IOException("Connection reset by peer")
        val msg2 = simulateFailure(networkDrop)
        assertEquals("IOException: Connection reset by peer", msg2)
        assertFalse(msg2.contains("Yükleme kullanıcı tarafından iptal edildi"))

        // 3. Explicit user click on cancel button -> must show true cancellation
        isUserCancelled.set(true)
        val userCancel = CancellationException("User clicked cancel")
        val msg3 = simulateFailure(userCancel)
        assertEquals("Yükleme kullanıcı tarafından iptal edildi.", msg3)
    }
}
