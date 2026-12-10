package com.telegramplus.directshare

import android.content.ContentResolver
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class GitHubCreatedRelease(
    val releaseId: Long,
    val tagName: String,
    val htmlUrl: String
)

data class GitHubUploadedAsset(
    val assetId: Long,
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

class GitHubApiException(
    val statusCode: Int,
    override val message: String
) : IOException(message)

/**
 * Retry-safe OkHttp RequestBody that streams through a 256 KB [BufferedInputStream] without
 * buffering the whole file in RAM, reports progress strictly on integer percentage changes
 * (plus completion), and supports immediate cooperative cancellation & OkHttp retries.
 */
open class StreamingSourceRequestBody(
    private val openInputStream: () -> InputStream,
    private val mediaType: MediaType,
    private val knownContentLength: Long,
    private val isCancelled: () -> Boolean = { false },
    private val onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
) : RequestBody() {

    companion object {
        const val CHUNK_SIZE_BYTES = 262_144
    }

    override fun contentType(): MediaType = mediaType

    override fun contentLength(): Long = if (knownContentLength >= 0L) knownContentLength else -1L

    override fun isOneShot(): Boolean = false

    override fun writeTo(sink: BufferedSink) {
        if (isCancelled()) {
            throw IOException("Yükleme kullanıcı tarafından iptal edildi.")
        }
        val rawStream = openInputStream()
        val bufferedInput = if (rawStream is BufferedInputStream) {
            rawStream
        } else {
            BufferedInputStream(rawStream, CHUNK_SIZE_BYTES)
        }
        val buffer = ByteArray(CHUNK_SIZE_BYTES)
        var totalSent = 0L
        var lastReportedPercent = -1

        bufferedInput.use { input ->
            while (true) {
                if (isCancelled()) {
                    throw IOException("Yükleme kullanıcı tarafından iptal edildi.")
                }
                val read = input.read(buffer)
                if (read == -1) break
                if (read > 0) {
                    sink.write(buffer, 0, read)
                    totalSent += read
                    if (knownContentLength > 0L) {
                        val percent = ((totalSent * 100L) / knownContentLength).toInt().coerceIn(0, 100)
                        if (percent != lastReportedPercent || totalSent >= knownContentLength) {
                            lastReportedPercent = percent
                            onProgress(totalSent, knownContentLength)
                        }
                    } else if (lastReportedPercent < 0) {
                        lastReportedPercent = 0
                        onProgress(totalSent, knownContentLength)
                    }
                }
            }
            sink.flush()
            val finalTotal = if (knownContentLength > 0L) knownContentLength else totalSent
            onProgress(totalSent, finalTotal)
        }
    }
}

class StreamingUriRequestBody(
    contentResolver: ContentResolver,
    uri: Uri,
    mediaType: MediaType,
    knownContentLength: Long,
    isCancelled: () -> Boolean = { false },
    onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
) : StreamingSourceRequestBody(
    openInputStream = {
        contentResolver.openInputStream(uri)
            ?: throw IOException("Seçilen dosya açılamadı.")
    },
    mediaType = mediaType,
    knownContentLength = knownContentLength,
    isCancelled = isCancelled,
    onProgress = onProgress
)

class GitHubReleaseApiClient(
    private val apiBaseUrl: String = API_BASE,
    private val uploadsBaseUrl: String = UPLOADS_BASE
) {

    companion object {
        private const val API_BASE = "https://api.github.com"
        private const val UPLOADS_BASE = "https://uploads.github.com"
        private const val WORKFLOW_PATH = ".github/workflows/auto-expire.yml"
        private const val RETRY_MAX_ATTEMPTS = 3
        private const val RETRY_DELAY_MS = 1_500L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val BINARY_MEDIA_TYPE = "application/octet-stream".toMediaType()
    }

    private val sharedConnectionPool = ConnectionPool(6, 5, TimeUnit.MINUTES)

    // Separate non-logging OkHttpClients with ConnectionPool + keep-alive so large streams never stall
    private val apiClient = OkHttpClient.Builder()
        .connectionPool(sharedConnectionPool)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val uploadClient = OkHttpClient.Builder()
        .connectionPool(sharedConnectionPool)
        .connectTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.MINUTES)
        .readTimeout(5, TimeUnit.MINUTES)
        .pingInterval(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val activeUploadCall = AtomicReference<Call?>(null)
    private val uploadCancelRequested = AtomicBoolean(false)

    fun cancelActiveUpload() {
        uploadCancelRequested.set(true)
        activeUploadCall.getAndSet(null)?.cancel()
    }

    fun isUploadCancelled(): Boolean = uploadCancelRequested.get()

    private fun Request.Builder.withGitHubHeaders(token: String): Request.Builder {
        return this
            .header("Authorization", "Bearer ${token.trim()}")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "TelegramTVPlus-Android")
            .header("Connection", "keep-alive")
    }

    suspend fun fetchAuthenticatedUsername(token: String): String = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        require(cleanToken.isNotBlank()) { "Lütfen geçerli bir GitHub Token girin." }

        val request = Request.Builder()
            .url("$apiBaseUrl/user")
            .withGitHubHeaders(cleanToken)
            .get()
            .build()

        apiClient.newCall(request).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
            }
            val login = JSONObject(bodyStr).optString("login", "").trim()
            if (login.isBlank()) {
                throw GitHubApiException(500, "GitHub kullanıcı adı okunamadı.")
            }
            login
        }
    }

    /**
     * Checks repo existence; creates private repo with auto_init if missing (404),
     * then polls GET /repos/{owner}/{repo} (up to 3 attempts) to guarantee visibility propagation.
     */
    suspend fun ensurePrivateRepoExists(
        token: String,
        owner: String,
        repoName: String
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val getReq = Request.Builder()
            .url("$apiBaseUrl/repos/$owner/$cleanRepo")
            .withGitHubHeaders(token)
            .get()
            .build()

        apiClient.newCall(getReq).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (resp.isSuccessful) {
                return@withContext JSONObject(bodyStr).optBoolean("private", true)
            }
            if (resp.code != 404) {
                throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
            }
        }

        val createBody = JSONObject().apply {
            put("name", cleanRepo)
            put("description", "Telegram TV+ 24h Auto-Expiring Direct Share Storage")
            put("private", true)
            put("auto_init", true)
        }.toString().toRequestBody(JSON_MEDIA_TYPE)

        val createReq = Request.Builder()
            .url("$apiBaseUrl/user/repos")
            .withGitHubHeaders(token)
            .post(createBody)
            .build()

        apiClient.newCall(createReq).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
            }
        }

        verifyRepoVisibility(
            token = token,
            owner = owner,
            repoName = cleanRepo,
            expectedPrivate = true
        )
    }

    /**
     * Polls GET /repos/{owner}/{repo} up to 3 times (1.5s interval) to confirm 200 OK
     * and, when [expectedPrivate] is specified, that `private == expectedPrivate`.
     */
    suspend fun verifyRepoVisibility(
        token: String,
        owner: String,
        repoName: String,
        expectedPrivate: Boolean? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        var lastError: GitHubApiException? = null

        repeat(RETRY_MAX_ATTEMPTS) { attempt ->
            currentCoroutineContext().ensureActive()
            val req = Request.Builder()
                .url("$apiBaseUrl/repos/$owner/$cleanRepo")
                .withGitHubHeaders(token)
                .get()
                .build()

            apiClient.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val actualPrivate = JSONObject(bodyStr).optBoolean("private", true)
                    if (expectedPrivate == null || actualPrivate == expectedPrivate) {
                        return@withContext actualPrivate
                    }
                    lastError = GitHubApiException(
                        409,
                        "GitHub depo görünürlüğü henüz güncellenmedi (private=$actualPrivate)."
                    )
                } else {
                    val err = GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
                    lastError = err
                    if (resp.code != 404 && resp.code != 422) {
                        throw err
                    }
                }
            }
            if (attempt < RETRY_MAX_ATTEMPTS - 1) {
                delay(RETRY_DELAY_MS)
            }
        }

        throw lastError ?: GitHubApiException(404, "GitHub deposu doğrulanamadı ($owner/$cleanRepo).")
    }

    suspend fun installOrUpdateAutoExpireWorkflow(
        token: String,
        owner: String,
        repoName: String
    ) = withContext(Dispatchers.IO) {
        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val contentBase64 = Base64.encodeToString(
            DirectShareUtils.buildAutoExpireWorkflowYaml().toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )

        executeWithRetryOn404Or422 {
            val existingSha = fetchExistingFileSha(token, owner, cleanRepo, WORKFLOW_PATH)
            val json = JSONObject().apply {
                put("message", "chore: install 24h auto-expire release cleanup workflow")
                put("content", contentBase64)
                if (!existingSha.isNullOrBlank()) {
                    put("sha", existingSha)
                }
            }
            val putReq = Request.Builder()
                .url("$apiBaseUrl/repos/$owner/$cleanRepo/contents/$WORKFLOW_PATH")
                .withGitHubHeaders(token)
                .put(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            apiClient.newCall(putReq).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
                }
            }
        }
    }

    private fun fetchExistingFileSha(
        token: String,
        owner: String,
        repoName: String,
        path: String
    ): String? {
        val getReq = Request.Builder()
            .url("$apiBaseUrl/repos/$owner/$repoName/contents/$path")
            .withGitHubHeaders(token)
            .get()
            .build()
        return apiClient.newCall(getReq).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bodyStr = resp.body?.string().orEmpty()
            runCatching { JSONObject(bodyStr).optString("sha", "").takeIf { it.isNotBlank() } }.getOrNull()
        }
    }

    suspend fun setRepoVisibility(
        token: String,
        owner: String,
        repoName: String,
        isPrivate: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val payload = JSONObject().apply {
            put("private", isPrivate)
        }.toString().toRequestBody(JSON_MEDIA_TYPE)

        executeWithRetryOn404Or422 {
            val request = Request.Builder()
                .url("$apiBaseUrl/repos/$owner/$cleanRepo")
                .withGitHubHeaders(token)
                .patch(payload)
                .build()

            apiClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
                }
            }
        }

        // Verify via GET /repos/{owner}/{repo} that visibility has propagated cleanly
        verifyRepoVisibility(
            token = token,
            owner = owner,
            repoName = cleanRepo,
            expectedPrivate = isPrivate
        )
    }

    suspend fun createRelease(
        token: String,
        owner: String,
        repoName: String,
        tagName: String,
        releaseName: String
    ): GitHubCreatedRelease = withContext(Dispatchers.IO) {
        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val payload = JSONObject().apply {
            put("tag_name", tagName)
            put("name", releaseName)
            put("body", "Telegram TV+ 24 saatlik direkt indirme bağlantısı")
            put("draft", false)
            put("prerelease", false)
        }.toString().toRequestBody(JSON_MEDIA_TYPE)

        executeWithRetryOn404Or422(
            shouldAbort = { uploadCancelRequested.get() }
        ) {
            val request = Request.Builder()
                .url("$apiBaseUrl/repos/$owner/$cleanRepo/releases")
                .withGitHubHeaders(token)
                .post(payload)
                .build()

            apiClient.newCall(request).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
                }
                val json = JSONObject(bodyStr)
                val id = json.optLong("id", -1L)
                if (id <= 0L) {
                    throw GitHubApiException(500, "Release ID alınamadı.")
                }
                GitHubCreatedRelease(
                    releaseId = id,
                    tagName = json.optString("tag_name", tagName),
                    htmlUrl = json.optString("html_url", "")
                )
            }
        }
    }

    suspend fun uploadReleaseAssetFromFile(
        token: String,
        owner: String,
        repoName: String,
        releaseId: Long,
        safeFileName: String,
        file: java.io.File,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
    ): GitHubUploadedAsset {
        require(file.exists() && file.length() > 0L) {
            "Yüklenecek önbellek dosyası bulunamadı veya boş (0 byte): ${file.name}"
        }
        return uploadReleaseAssetFromSource(
            token = token,
            owner = owner,
            repoName = repoName,
            releaseId = releaseId,
            safeFileName = safeFileName,
            knownFileSize = file.length(),
            openInputStream = { java.io.FileInputStream(file) },
            onProgress = onProgress
        )
    }

    suspend fun uploadReleaseAssetStreaming(
        token: String,
        owner: String,
        repoName: String,
        releaseId: Long,
        safeFileName: String,
        contentResolver: ContentResolver,
        fileUri: Uri,
        knownFileSize: Long,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
    ): GitHubUploadedAsset {
        return uploadReleaseAssetFromSource(
            token = token,
            owner = owner,
            repoName = repoName,
            releaseId = releaseId,
            safeFileName = safeFileName,
            knownFileSize = knownFileSize,
            openInputStream = {
                contentResolver.openInputStream(fileUri)
                    ?: throw IOException("Seçilen dosya açılamadı.")
            },
            onProgress = onProgress
        )
    }

    suspend fun uploadReleaseAssetFromSource(
        token: String,
        owner: String,
        repoName: String,
        releaseId: Long,
        safeFileName: String,
        knownFileSize: Long,
        openInputStream: () -> InputStream,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
    ): GitHubUploadedAsset = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        uploadCancelRequested.set(false)

        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val encodedName = DirectShareUtils.urlEncodeAssetName(safeFileName)
        val uploadUrl = "$uploadsBaseUrl/repos/$owner/$cleanRepo/releases/$releaseId/assets?name=$encodedName"

        val requestBody = StreamingSourceRequestBody(
            openInputStream = openInputStream,
            mediaType = BINARY_MEDIA_TYPE,
            knownContentLength = knownFileSize,
            isCancelled = { uploadCancelRequested.get() },
            onProgress = onProgress
        )

        executeWithRetryOn404Or422(
            shouldAbort = { uploadCancelRequested.get() }
        ) {
            if (uploadCancelRequested.get()) {
                throw CancellationException("Yükleme kullanıcı tarafından iptal edildi.")
            }
            val request = Request.Builder()
                .url(uploadUrl)
                .withGitHubHeaders(token)
                .post(requestBody)
                .build()

            val call = uploadClient.newCall(request)
            activeUploadCall.set(call)
            try {
                call.execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
                    }
                    val json = JSONObject(bodyStr)
                    val downloadUrl = json.optString("browser_download_url", "").trim()
                    if (downloadUrl.isBlank()) {
                        throw GitHubApiException(500, "İndirme bağlantısı (browser_download_url) döndürülmedi.")
                    }
                    GitHubUploadedAsset(
                        assetId = json.optLong("id", 0L),
                        name = json.optString("name", safeFileName),
                        downloadUrl = downloadUrl,
                        sizeBytes = json.optLong("size", knownFileSize.coerceAtLeast(0L))
                    )
                }
            } catch (ioe: IOException) {
                if (uploadCancelRequested.get()) {
                    throw CancellationException("Yükleme kullanıcı tarafından iptal edildi.", ioe)
                }
                throw ioe
            } finally {
                activeUploadCall.compareAndSet(call, null)
            }
        }
    }

    suspend fun deleteReleaseAndTag(
        token: String,
        owner: String,
        repoName: String,
        releaseId: Long,
        tagName: String
    ) = withContext(Dispatchers.IO) {
        if (releaseId <= 0L) return@withContext
        val cleanRepo = repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val delReleaseReq = Request.Builder()
            .url("$apiBaseUrl/repos/$owner/$cleanRepo/releases/$releaseId")
            .withGitHubHeaders(token)
            .delete()
            .build()

        apiClient.newCall(delReleaseReq).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 404) {
                val bodyStr = resp.body?.string().orEmpty()
                throw GitHubApiException(resp.code, parseGitHubError(resp.code, bodyStr))
            }
        }

        if (tagName.isNotBlank()) {
            val delTagReq = Request.Builder()
                .url("$apiBaseUrl/repos/$owner/$cleanRepo/git/refs/tags/$tagName")
                .withGitHubHeaders(token)
                .delete()
                .build()
            runCatching {
                apiClient.newCall(delTagReq).execute().close()
            }
        }
    }

    private suspend fun <T> executeWithRetryOn404Or422(
        maxAttempts: Int = RETRY_MAX_ATTEMPTS,
        delayMs: Long = RETRY_DELAY_MS,
        shouldAbort: () -> Boolean = { false },
        block: suspend () -> T
    ): T {
        var lastError: GitHubApiException? = null
        repeat(maxAttempts) { attempt ->
            currentCoroutineContext().ensureActive()
            if (shouldAbort()) {
                throw CancellationException("Yükleme kullanıcı tarafından iptal edildi.")
            }
            try {
                return block()
            } catch (e: GitHubApiException) {
                lastError = e
                val retryable = e.statusCode == 404 || e.statusCode == 422
                if (!retryable || attempt >= maxAttempts - 1 || shouldAbort()) {
                    throw e
                }
                delay(delayMs)
            }
        }
        throw lastError ?: GitHubApiException(500, "GitHub API isteği başarısız oldu.")
    }

    private fun parseGitHubError(code: Int, rawBody: String): String {
        val parsedJson = runCatching { JSONObject(rawBody) }.getOrNull()
        val apiMessage = parsedJson?.optString("message", "").orEmpty()
        val errorsDetails = runCatching {
            val errorsArr = parsedJson?.optJSONArray("errors")
            if (errorsArr != null && errorsArr.length() > 0) {
                (0 until errorsArr.length()).mapNotNull { idx ->
                    val obj = errorsArr.optJSONObject(idx)
                    val field = obj?.optString("field")?.takeIf { it.isNotBlank() }
                    val codeStr = obj?.optString("code")?.takeIf { it.isNotBlank() }
                    val msg = obj?.optString("message")?.takeIf { it.isNotBlank() }
                    listOfNotNull(field, codeStr, msg).joinToString(":")
                }.joinToString("; ")
            } else null
        }.getOrNull()
        val extra = listOfNotNull(apiMessage.takeIf { it.isNotBlank() }, errorsDetails).joinToString(" - ")
        val bodySnippet = rawBody.replace("\n", " ").trim().take(150)
        return when (code) {
            401 -> "HTTP 401: GitHub Token geçersiz veya süresi dolmuş. Gövde: $bodySnippet"
            403 -> "HTTP 403: GitHub yetkisi yetersiz veya oran sınırı aşıldı ($extra). Gövde: $bodySnippet"
            404 -> "HTTP 404: Depo veya release hazır değil ($extra). Gövde: $bodySnippet"
            422 -> "HTTP 422: GitHub doğrulama hatası ($extra). Gövde: $bodySnippet"
            else -> "HTTP $code: ${extra.ifBlank { "İşlem tamamlanamadı" }}. Gövde: $bodySnippet"
        }
    }
}
