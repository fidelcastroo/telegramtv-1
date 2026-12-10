package com.telegramplus.directshare

import androidx.compose.runtime.Immutable
import com.squareup.moshi.JsonClass
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale

const val DEFAULT_DIRECT_SHARE_REPO = "tgtv-files"
const val DIRECT_SHARE_EXPIRY_MILLIS = 24L * 60L * 60L * 1000L
const val SOURCE_GITHUB_DIRECT = "GITHUB_DIRECT"
const val SOURCE_TELEGRAM_CLOUD = "TELEGRAM_CLOUD"

@Immutable
@JsonClass(generateAdapter = true)
data class DirectShareActiveLink(
    val releaseId: Long,
    val tagName: String,
    val fileName: String,
    val safeFileName: String,
    val fileSizeBytes: Long,
    val downloadUrl: String,
    val createdAtMs: Long,
    val expiresAtMs: Long
)

@Immutable
@JsonClass(generateAdapter = true)
data class DirectShareHistoryItem(
    val releaseId: Long,
    val tagName: String,
    val fileName: String,
    val safeFileName: String,
    val fileSizeBytes: Long,
    val downloadUrl: String,
    val createdAtMs: Long
)

@Immutable
@JsonClass(generateAdapter = true)
data class CloudFileDirectLinkMeta(
    val fileId: String,
    val fileName: String,
    val safeFileName: String,
    val mimeType: String = "application/octet-stream",
    val folderPath: String = "/",
    val parentFolderId: String = "root",
    val totalSize: Long = 0L,
    val sourceType: String = SOURCE_GITHUB_DIRECT,
    val directUrl: String = "",
    val releaseId: Long = 0L,
    val tagName: String = "",
    val directCreatedAtMs: Long = 0L,
    val directExpiresAtMs: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    fun isLinkActive(isRepoPrivate: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean {
        return !isRepoPrivate &&
            directUrl.isNotBlank() &&
            directExpiresAtMs > nowMs
    }
}

@Immutable
data class DirectSharePersistedState(
    val githubToken: String = "",
    val githubOwner: String = "",
    val repoName: String = DEFAULT_DIRECT_SHARE_REPO,
    val isRepoPrivate: Boolean = true,
    val lastShareAtMs: Long = 0L,
    val activeLink: DirectShareActiveLink? = null,
    val history: List<DirectShareHistoryItem> = emptyList(),
    val fileLinksByFileId: Map<String, CloudFileDirectLinkMeta> = emptyMap()
)

@Immutable
data class DirectShareUploadProgress(
    val fileId: String = "",
    val fileName: String = "",
    val safeFileName: String = "",
    val bytesSent: Long = 0L,
    val totalBytes: Long = 0L,
    val percent: Int = 0,
    val stageLabel: String = ""
)

@Immutable
data class DirectShareUiState(
    val githubTokenInput: String = "",
    val repoNameInput: String = DEFAULT_DIRECT_SHARE_REPO,
    val detectedOwner: String = "",
    val isRepoReady: Boolean = false,
    val isRepoPrivate: Boolean = true,
    val isPreparingRepo: Boolean = false,
    val isUploading: Boolean = false,
    val activeUploadFileId: String? = null,
    val isTogglingPrivacy: Boolean = false,
    val isSyncingCloud: Boolean = false,
    val deletingReleaseId: Long? = null,
    val uploadProgress: DirectShareUploadProgress? = null,
    val activeLink: DirectShareActiveLink? = null,
    val remainingMillis: Long = 0L,
    val history: List<DirectShareHistoryItem> = emptyList(),
    val fileLinksByFileId: Map<String, CloudFileDirectLinkMeta> = emptyMap(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

sealed interface DirectShareUiEvent {
    data class CopyAndNotify(val url: String, val message: String) : DirectShareUiEvent
    data class OpenSystemShare(val fileName: String, val url: String) : DirectShareUiEvent
    data class ShowMessage(val message: String, val isError: Boolean = false) : DirectShareUiEvent
}

object DirectShareUtils {

    private val TURKISH_CHAR_MAP = mapOf(
        'ç' to 'c', 'Ç' to 'C',
        'ğ' to 'g', 'Ğ' to 'G',
        'ı' to 'i', 'İ' to 'I',
        'ö' to 'o', 'Ö' to 'O',
        'ş' to 's', 'Ş' to 'S',
        'ü' to 'u', 'Ü' to 'U'
    )

    fun sanitizeFileNameForGithub(rawName: String): String {
        val trimmed = rawName.trim().ifBlank { "dosya" }
        val lastDot = trimmed.lastIndexOf('.')
        val hasValidExt = lastDot > 0 && lastDot < trimmed.length - 1
        val rawBase = if (hasValidExt) trimmed.substring(0, lastDot) else trimmed
        val rawExt = if (hasValidExt) trimmed.substring(lastDot + 1) else ""

        val cleanBase = normalizeAsciiSegment(rawBase).ifBlank { "dosya" }.take(80)
        val cleanExt = normalizeAsciiSegment(rawExt)
            .replace("-", "")
            .replace(".", "")
            .lowercase(Locale.US)
            .take(16)

        return if (cleanExt.isNotBlank()) "$cleanBase.$cleanExt" else cleanBase
    }

    private fun normalizeAsciiSegment(input: String): String {
        val mapped = buildString(input.length) {
            for (ch in input) {
                append(TURKISH_CHAR_MAP[ch] ?: ch)
            }
        }
        val decomposed = Normalizer.normalize(mapped, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return decomposed
            .replace(Regex("\\s+"), "-")
            .replace(Regex("[^A-Za-z0-9._-]"), "-")
            .replace(Regex("-{2,}"), "-")
            .trim('-', '.')
    }

    fun urlEncodeAssetName(name: String): String {
        return URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    fun formatRemainingCountdown(remainingMillis: Long): String {
        if (remainingMillis <= 0L) {
            return "Süre doldu - Otomatik Private uygulanıyor"
        }
        val totalSeconds = remainingMillis / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return "Kalan Süre: ${hours}s ${minutes.toString().padStart(2, '0')}dk ${seconds.toString().padStart(2, '0')}sn - Süre dolunca otomatik Private olur"
    }

    fun isExpired(lastShareAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        return lastShareAtMs > 0L && (nowMs - lastShareAtMs) >= DIRECT_SHARE_EXPIRY_MILLIS
    }

    fun buildAutoExpireWorkflowYaml(): String = """
        |name: Auto Expire 24h Direct Share Releases
        |
        |on:
        |  schedule:
        |    - cron: '0 * * * *'
        |  workflow_dispatch:
        |
        |permissions:
        |  contents: write
        |
        |jobs:
        |  cleanup-expired-releases:
        |    runs-on: ubuntu-latest
        |    steps:
        |      - name: Delete releases and tags older than 24 hours
        |        uses: actions/github-script@v7
        |        with:
        |          script: |
        |            const owner = context.repo.owner;
        |            const repo = context.repo.repo;
        |            const cutoffMs = Date.now() - (24 * 60 * 60 * 1000);
        |            const releases = await github.paginate(github.rest.repos.listReleases, {
        |              owner,
        |              repo,
        |              per_page: 100
        |            });
        |            for (const rel of releases) {
        |              const publishedAt = Date.parse(rel.published_at || rel.created_at || '');
        |              if (!Number.isNaN(publishedAt) && publishedAt <= cutoffMs) {
        |                core.info('Deleting expired release ' + rel.id + ' (tag: ' + rel.tag_name + ')');
        |                await github.rest.repos.deleteRelease({
        |                  owner,
        |                  repo,
        |                  release_id: rel.id
        |                });
        |                if (rel.tag_name) {
        |                  try {
        |                    await github.rest.git.deleteRef({
        |                      owner,
        |                      repo,
        |                      ref: 'tags/' + rel.tag_name
        |                    });
        |                  } catch (e) {
        |                    core.warning('Tag delete skipped for ' + rel.tag_name + ': ' + e.message);
        |                  }
        |                }
        |              }
        |            }
    """.trimMargin() + "\n"
}
