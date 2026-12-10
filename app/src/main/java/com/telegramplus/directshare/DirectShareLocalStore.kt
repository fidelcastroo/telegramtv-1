package com.telegramplus.directshare

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.telegramplus.cloud.FirebaseErrorUtils
import com.telegramplus.cloud.OperationType
import com.telegramplus.cloud.SafeFirebaseProvider
import com.telegramplus.data.local.TelegramVfsDao
import com.telegramplus.data.local.TelegramVfsFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class DirectShareLocalStore(private val context: Context) {

    companion object {
        private const val TAG = "DirectShareStore"
        private const val PREFS_FILE = "tgtv_direct_share_encrypted_prefs"
        private const val KEY_GITHUB_TOKEN = "github_token"
        private const val KEY_GITHUB_OWNER = "github_owner"
        private const val KEY_REPO_NAME = "repo_name"
        private const val KEY_IS_REPO_PRIVATE = "is_repo_private"
        private const val KEY_LAST_SHARE_AT_MS = "last_share_at_ms"
        private const val KEY_ACTIVE_LINK_JSON = "active_link_json"
        private const val KEY_HISTORY_JSON = "history_json"
        private const val KEY_FILE_LINKS_JSON = "file_links_json"
        private const val MAX_HISTORY_ITEMS = 50
    }

    private val moshi: Moshi = Moshi.Builder().build()
    private val activeLinkAdapter = moshi.adapter(DirectShareActiveLink::class.java)
    private val historyListAdapter = moshi.adapter<List<DirectShareHistoryItem>>(
        Types.newParameterizedType(List::class.java, DirectShareHistoryItem::class.java)
    )
    private val fileLinksMapAdapter = moshi.adapter<Map<String, CloudFileDirectLinkMeta>>(
        Types.newParameterizedType(Map::class.java, String::class.java, CloudFileDirectLinkMeta::class.java)
    )

    private val encryptedPrefs: SharedPreferences by lazy { createOrRecoverEncryptedPrefs() }

    private fun firestoreOrNull(): FirebaseFirestore? = SafeFirebaseProvider.getFirestore(context)

    private fun authOrNull(): FirebaseAuth? = SafeFirebaseProvider.getAuth(context)

    private val _state = MutableStateFlow(readSnapshot())
    val state: StateFlow<DirectSharePersistedState> = _state.asStateFlow()

    private fun createOrRecoverEncryptedPrefs(): SharedPreferences {
        return try {
            createEncryptedPrefs()
        } catch (e: Exception) {
            Log.w(TAG, "EncryptedSharedPreferences recovery triggered: ${e.javaClass.simpleName}")
            runCatching { context.deleteSharedPreferences(PREFS_FILE) }
            try {
                createEncryptedPrefs()
            } catch (fallbackErr: Exception) {
                Log.e(TAG, "EncryptedSharedPreferences unavailable, falling back to private prefs", fallbackErr)
                context.getSharedPreferences("${PREFS_FILE}_fallback", Context.MODE_PRIVATE)
            }
        }
    }

    private fun createEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun readSnapshot(): DirectSharePersistedState {
        val token = encryptedPrefs.getString(KEY_GITHUB_TOKEN, "").orEmpty()
        val owner = encryptedPrefs.getString(KEY_GITHUB_OWNER, "").orEmpty()
        val repo = encryptedPrefs.getString(KEY_REPO_NAME, DEFAULT_DIRECT_SHARE_REPO)
            .orEmpty()
            .ifBlank { DEFAULT_DIRECT_SHARE_REPO }
        val isPrivate = encryptedPrefs.getBoolean(KEY_IS_REPO_PRIVATE, true)
        val lastShareAtMs = encryptedPrefs.getLong(KEY_LAST_SHARE_AT_MS, 0L).coerceAtLeast(0L)
        val activeLinkJson = encryptedPrefs.getString(KEY_ACTIVE_LINK_JSON, "").orEmpty()
        val historyJson = encryptedPrefs.getString(KEY_HISTORY_JSON, "[]").orEmpty()
        val fileLinksJson = encryptedPrefs.getString(KEY_FILE_LINKS_JSON, "{}").orEmpty()

        val activeLink = activeLinkJson.takeIf { it.isNotBlank() }?.let {
            runCatching { activeLinkAdapter.fromJson(it) }.getOrNull()
        }
        val history = runCatching {
            historyListAdapter.fromJson(historyJson).orEmpty()
        }.getOrDefault(emptyList())
        val fileLinks = runCatching {
            fileLinksMapAdapter.fromJson(fileLinksJson).orEmpty()
        }.getOrDefault(emptyMap())

        return DirectSharePersistedState(
            githubToken = token,
            githubOwner = owner,
            repoName = repo,
            isRepoPrivate = isPrivate,
            lastShareAtMs = lastShareAtMs,
            activeLink = activeLink,
            history = history,
            fileLinksByFileId = fileLinks
        )
    }

    suspend fun updateLocal(transform: (DirectSharePersistedState) -> DirectSharePersistedState): DirectSharePersistedState {
        return withContext(Dispatchers.IO) {
            val current = readSnapshot()
            val updated = transform(current).let { next ->
                next.copy(
                    repoName = next.repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO },
                    history = next.history.take(MAX_HISTORY_ITEMS)
                )
            }
            writeSnapshotToPrefs(updated)
            _state.value = updated
            updated
        }
    }

    private fun writeSnapshotToPrefs(snapshot: DirectSharePersistedState) {
        val activeJson = snapshot.activeLink?.let { runCatching { activeLinkAdapter.toJson(it) }.getOrNull() }.orEmpty()
        val historyJson = runCatching { historyListAdapter.toJson(snapshot.history) }.getOrDefault("[]")
        val fileLinksJson = runCatching { fileLinksMapAdapter.toJson(snapshot.fileLinksByFileId) }.getOrDefault("{}")
        encryptedPrefs.edit()
            .putString(KEY_GITHUB_TOKEN, snapshot.githubToken)
            .putString(KEY_GITHUB_OWNER, snapshot.githubOwner)
            .putString(KEY_REPO_NAME, snapshot.repoName)
            .putBoolean(KEY_IS_REPO_PRIVATE, snapshot.isRepoPrivate)
            .putLong(KEY_LAST_SHARE_AT_MS, snapshot.lastShareAtMs)
            .putString(KEY_ACTIVE_LINK_JSON, activeJson)
            .putString(KEY_HISTORY_JSON, historyJson)
            .putString(KEY_FILE_LINKS_JSON, fileLinksJson)
            .apply()
    }

    suspend fun syncToCloudIfSignedIn(snapshot: DirectSharePersistedState = readSnapshot()): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firebaseAuth = authOrNull() ?: return@withContext Result.success(Unit)
            val db = firestoreOrNull() ?: return@withContext Result.success(Unit)
            val uid = firebaseAuth.currentUser?.uid ?: return@withContext Result.success(Unit)
            val path = "users/$uid"
            try {
                val activeJson = snapshot.activeLink
                    ?.let { runCatching { activeLinkAdapter.toJson(it) }.getOrNull() }
                    .orEmpty()
                    .take(15_500)
                val historyJson = runCatching {
                    historyListAdapter.toJson(snapshot.history.take(MAX_HISTORY_ITEMS))
                }.getOrDefault("[]").take(240_000)

                val payload = hashMapOf<String, Any>(
                    "ownerUid" to uid,
                    "githubToken" to snapshot.githubToken.trim().take(500),
                    "githubOwner" to snapshot.githubOwner.trim().take(120),
                    "repoName" to snapshot.repoName.trim().ifBlank { DEFAULT_DIRECT_SHARE_REPO }.take(120),
                    "isRepoPrivate" to snapshot.isRepoPrivate,
                    "lastShareAtMs" to snapshot.lastShareAtMs.coerceAtLeast(0L),
                    "activeLinkJson" to activeJson,
                    "historyJson" to historyJson,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.document(path).set(payload).await()
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.WRITE, path)
                Result.failure(IllegalStateException(msg, e))
            }
        }

    suspend fun saveCloudFileMetaToFirestore(meta: CloudFileDirectLinkMeta): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firebaseAuth = authOrNull() ?: return@withContext Result.success(Unit)
            val db = firestoreOrNull() ?: return@withContext Result.success(Unit)
            val uid = firebaseAuth.currentUser?.uid ?: return@withContext Result.success(Unit)
            val cleanFileId = meta.fileId.trim().take(160)
            if (cleanFileId.isBlank()) return@withContext Result.success(Unit)
            val path = "users/$uid/files/$cleanFileId"
            try {
                val cleanSourceType = if (meta.sourceType == SOURCE_TELEGRAM_CLOUD) {
                    SOURCE_TELEGRAM_CLOUD
                } else {
                    SOURCE_GITHUB_DIRECT
                }
                val payload = hashMapOf<String, Any>(
                    "ownerUid" to uid,
                    "fileId" to cleanFileId,
                    "fileName" to meta.fileName.trim().ifBlank { "dosya" }.take(300),
                    "safeFileName" to meta.safeFileName.trim().ifBlank { "dosya" }.take(300),
                    "mimeType" to meta.mimeType.trim().ifBlank { "application/octet-stream" }.take(160),
                    "folderPath" to meta.folderPath.trim().ifBlank { "/" }.take(512),
                    "parentFolderId" to meta.parentFolderId.trim().ifBlank { "root" }.take(160),
                    "totalSize" to meta.totalSize.coerceAtLeast(0L),
                    "sourceType" to cleanSourceType,
                    "directUrl" to meta.directUrl.trim().take(2048),
                    "releaseId" to meta.releaseId.coerceAtLeast(0L),
                    "tagName" to meta.tagName.trim().take(128),
                    "directCreatedAtMs" to meta.directCreatedAtMs.coerceAtLeast(0L),
                    "directExpiresAtMs" to meta.directExpiresAtMs.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.document(path).set(payload).await()
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.WRITE, path)
                Result.failure(IllegalStateException(msg, e))
            }
        }

    suspend fun deleteCloudFileMetaFromFirestore(fileId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firebaseAuth = authOrNull() ?: return@withContext Result.success(Unit)
            val db = firestoreOrNull() ?: return@withContext Result.success(Unit)
            val uid = firebaseAuth.currentUser?.uid ?: return@withContext Result.success(Unit)
            val cleanFileId = fileId.trim()
            if (cleanFileId.isBlank()) return@withContext Result.success(Unit)
            val path = "users/$uid/files/$cleanFileId"
            try {
                db.document(path).delete().await()
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.DELETE, path)
                Result.failure(IllegalStateException(msg, e))
            }
        }

    suspend fun pullFromCloudIfSignedIn(vfsDao: TelegramVfsDao? = null): Result<DirectSharePersistedState?> =
        withContext(Dispatchers.IO) {
            val firebaseAuth = authOrNull() ?: return@withContext Result.success(null)
            val db = firestoreOrNull() ?: return@withContext Result.success(null)
            val uid = firebaseAuth.currentUser?.uid ?: return@withContext Result.success(null)
            val profilePath = "users/$uid"
            val filesCollectionPath = "users/$uid/files"
            try {
                val doc = db.document(profilePath).get().await()
                val filesSnap = runCatching { db.collection(filesCollectionPath).get().await() }.getOrNull()

                val local = readSnapshot()
                val mergedFileLinks = LinkedHashMap<String, CloudFileDirectLinkMeta>(local.fileLinksByFileId)
                val vfsToHydrate = ArrayList<TelegramVfsFileEntity>()

                if (filesSnap != null && !filesSnap.isEmpty) {
                    for (fileDoc in filesSnap.documents) {
                        val fileId = fileDoc.getString("fileId").orEmpty().trim()
                        if (fileId.isBlank()) continue
                        val cloudMeta = CloudFileDirectLinkMeta(
                            fileId = fileId,
                            fileName = fileDoc.getString("fileName").orEmpty().ifBlank { "dosya" },
                            safeFileName = fileDoc.getString("safeFileName").orEmpty().ifBlank { "dosya" },
                            mimeType = fileDoc.getString("mimeType").orEmpty().ifBlank { "application/octet-stream" },
                            folderPath = fileDoc.getString("folderPath").orEmpty().ifBlank { "/" },
                            parentFolderId = fileDoc.getString("parentFolderId").orEmpty().ifBlank { "root" },
                            totalSize = (fileDoc.getLong("totalSize") ?: 0L).coerceAtLeast(0L),
                            sourceType = fileDoc.getString("sourceType").orEmpty().ifBlank { SOURCE_GITHUB_DIRECT },
                            directUrl = fileDoc.getString("directUrl").orEmpty(),
                            releaseId = (fileDoc.getLong("releaseId") ?: 0L).coerceAtLeast(0L),
                            tagName = fileDoc.getString("tagName").orEmpty(),
                            directCreatedAtMs = (fileDoc.getLong("directCreatedAtMs") ?: 0L).coerceAtLeast(0L),
                            directExpiresAtMs = (fileDoc.getLong("directExpiresAtMs") ?: 0L).coerceAtLeast(0L),
                            updatedAtMs = fileDoc.getTimestamp("updatedAt")?.toDate()?.time
                                ?: (fileDoc.getLong("directCreatedAtMs") ?: 0L)
                        )
                        val existingLocal = mergedFileLinks[fileId]
                        if (existingLocal == null || cloudMeta.directCreatedAtMs >= existingLocal.directCreatedAtMs) {
                            mergedFileLinks[fileId] = cloudMeta
                        }
                        if (cloudMeta.sourceType == SOURCE_GITHUB_DIRECT) {
                            vfsToHydrate.add(
                                TelegramVfsFileEntity(
                                    fileId = cloudMeta.fileId,
                                    fileName = cloudMeta.fileName,
                                    totalSize = cloudMeta.totalSize,
                                    mimeType = cloudMeta.mimeType,
                                    folderPath = cloudMeta.folderPath,
                                    parentFolderId = cloudMeta.parentFolderId,
                                    channelId = 0L,
                                    isChunked = false,
                                    chunkSize = 0L,
                                    isFolder = false,
                                    isStarred = false,
                                    isDeleted = false,
                                    firstMessageId = 0L,
                                    createdAt = cloudMeta.directCreatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                                    updatedAt = cloudMeta.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }

                if (vfsDao != null && vfsToHydrate.isNotEmpty()) {
                    val existingMap = vfsDao.getAllFilesSnapshot().associateBy { it.fileId }
                    val missingEntries = vfsToHydrate.filter { !existingMap.containsKey(it.fileId) }
                    if (missingEntries.isNotEmpty()) {
                        vfsDao.upsertFiles(missingEntries)
                    }
                }

                val merged = if (doc.exists()) {
                    val cloudToken = doc.getString("githubToken").orEmpty()
                    val cloudOwner = doc.getString("githubOwner").orEmpty()
                    val cloudRepo = doc.getString("repoName").orEmpty().ifBlank { DEFAULT_DIRECT_SHARE_REPO }
                    val cloudIsPrivate = doc.getBoolean("isRepoPrivate") ?: local.isRepoPrivate
                    val cloudLastShareAt = (doc.getLong("lastShareAtMs") ?: 0L).coerceAtLeast(0L)
                    val cloudActiveJson = doc.getString("activeLinkJson").orEmpty()
                    val cloudHistoryJson = doc.getString("historyJson").orEmpty()

                    val cloudActive = cloudActiveJson.takeIf { it.isNotBlank() }?.let {
                        runCatching { activeLinkAdapter.fromJson(it) }.getOrNull()
                    }
                    val cloudHistory = cloudHistoryJson.takeIf { it.isNotBlank() }?.let {
                        runCatching { historyListAdapter.fromJson(it) }.getOrNull()
                    }.orEmpty()

                    val mergedHistory = (local.history + cloudHistory)
                        .distinctBy { it.releaseId }
                        .sortedByDescending { it.createdAtMs }
                        .take(MAX_HISTORY_ITEMS)

                    val useCloudShareClock = cloudLastShareAt > local.lastShareAtMs
                    DirectSharePersistedState(
                        githubToken = local.githubToken.ifBlank { cloudToken },
                        githubOwner = local.githubOwner.ifBlank { cloudOwner },
                        repoName = if (local.githubToken.isNotBlank()) local.repoName else cloudRepo,
                        isRepoPrivate = if (useCloudShareClock) cloudIsPrivate else local.isRepoPrivate,
                        lastShareAtMs = maxOf(local.lastShareAtMs, cloudLastShareAt),
                        activeLink = if (useCloudShareClock) cloudActive else (local.activeLink ?: cloudActive),
                        history = mergedHistory,
                        fileLinksByFileId = mergedFileLinks
                    )
                } else {
                    local.copy(fileLinksByFileId = mergedFileLinks)
                }

                writeSnapshotToPrefs(merged)
                _state.value = merged
                Result.success(merged)
            } catch (e: Exception) {
                val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.GET, profilePath)
                Result.failure(IllegalStateException(msg, e))
            }
        }
}
