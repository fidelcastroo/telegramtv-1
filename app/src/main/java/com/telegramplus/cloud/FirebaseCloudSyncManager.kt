package com.telegramplus.cloud

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.telegramplus.R
import com.telegramplus.data.local.AppThemeMode
import com.telegramplus.data.local.AudioEnhancementMode
import com.telegramplus.data.local.CatalogVirtualEpisodeEntity
import com.telegramplus.data.local.CourseEntity
import com.telegramplus.data.local.CourseLessonEntity
import com.telegramplus.data.local.CourseStatsEntity
import com.telegramplus.data.local.CustomPlaylistEntity
import com.telegramplus.data.local.CustomPlaylistItemEntity
import com.telegramplus.data.local.DriveDatabase
import com.telegramplus.data.local.LocalAuthCrypto
import com.telegramplus.data.local.MovieCategoryEntity
import com.telegramplus.data.local.MovieEntity
import com.telegramplus.data.local.PlaybackProgressEntity
import com.telegramplus.data.local.ProfileConstraints
import com.telegramplus.data.local.ProfileEntity
import com.telegramplus.data.local.ProfilePreferenceWeightEntity
import com.telegramplus.data.local.SettingsStore
import com.telegramplus.data.local.TelegramVfsChunkEntity
import com.telegramplus.data.local.TelegramVfsFileEntity
import com.telegramplus.data.local.VirtualEpisodeEntity
import com.telegramplus.data.local.WatchedArchiveEntity
import com.telegramplus.engine.TechLogStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicBoolean

@Immutable
data class GoogleAuthUser(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String?
)

@Immutable
data class CloudSyncStatus(
    val isAuthBusy: Boolean = false,
    val isSyncing: Boolean = false,
    val lastSyncedAtMs: Long? = null,
    val error: String? = null
)

@JsonClass(generateAdapter = true)
data class SyncProfileDto(
    val id: String,
    val name: String,
    val avatarColorIndex: Int = 0,
    val faceStyleIndex: Int = 0,
    val pinHash: String? = null,
    val isChild: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncPlaybackDto(
    val recordKey: String,
    val accountEmail: String,
    val fileId: String,
    val positionMs: Long,
    val durationMs: Long,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncArchiveDto(
    val id: String,
    val title: String,
    val posterUriOrUrl: String? = null,
    val durationMinutes: Int = 0,
    val overview: String = "",
    val categoryName: String? = null,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val watchedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncCustomPlaylistDto(
    val id: String,
    val profileId: String,
    val name: String,
    val isPreset: Boolean = false,
    val presetType: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncCustomPlaylistItemDto(
    val recordKey: String,
    val playlistId: String,
    val profileId: String,
    val itemKey: String,
    val itemId: String,
    val mediaType: String,
    val title: String,
    val posterUrl: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val genresCsv: String = "",
    val castCsv: String = "",
    val tagsCsv: String = "",
    val sourceType: String = "TELEGRAM",
    val movieId: String = "",
    val addedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncPreferenceWeightDto(
    val recordKey: String,
    val profileId: String,
    val weightType: String,
    val label: String,
    val score: Double = 0.0,
    val positiveEvents: Int = 0,
    val negativeEvents: Int = 0,
    val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncProgressBundleDto(
    val playbackProgress: List<SyncPlaybackDto> = emptyList(),
    val customPlaylists: List<SyncCustomPlaylistDto> = emptyList(),
    val customPlaylistItems: List<SyncCustomPlaylistItemDto> = emptyList(),
    val profileWeights: List<SyncPreferenceWeightDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SyncPrefsDto(
    val activeProfileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val catalogRowOrderCsv: String = "",
    val preferredVideoQualityId: String = "auto",
    val themeMode: String = AppThemeMode.AMOLED.name,
    val subtitleFontSizeScale: Float = 1.0f,
    val audioEnhancementMode: String = AudioEnhancementMode.MEDIUM.name
)

@JsonClass(generateAdapter = true)
data class SyncCourseDto(
    val id: String,
    val title: String,
    val description: String = "",
    val coverUriOrUrl: String? = null,
    val accountEmail: String? = null,
    val isCompleted: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncCourseLessonDto(
    val id: String,
    val courseId: String,
    val title: String,
    val sourceType: String,
    val driveFileId: String? = null,
    val localUri: String? = null,
    val accountEmail: String? = null,
    val mimeType: String = "video/mp4",
    val thumbnailUrl: String? = null,
    val sortOrder: Int = 0,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isCompleted: Boolean = false,
    val completedAt: Long? = null
)

@JsonClass(generateAdapter = true)
data class SyncCourseStatsDto(
    val dateKey: String,
    val studySeconds: Long = 0L,
    val lessonsCompletedCount: Int = 0,
    val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncMovieCategoryDto(
    val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val createdAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncMovieDto(
    val id: String,
    val title: String,
    val overview: String = "",
    val categoryId: String? = null,
    val sourceType: String,
    val driveFileId: String? = null,
    val localUri: String? = null,
    val accountEmail: String? = null,
    val mimeType: String = "video/mp4",
    val posterUriOrUrl: String? = null,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val virtualEpisodeMinutes: Int? = null,
    val subtitleVttContent: String? = null,
    val subtitleName: String? = null,
    val subtitleOffsetY: Float = 0.12f,
    val subtitleFontScale: Float = 1.0f,
    val subtitle2VttContent: String? = null,
    val subtitle2Name: String? = null,
    val subtitle2OffsetY: Float = 0.78f,
    val subtitle2FontScale: Float = 1.0f,
    val subtitle1Enabled: Boolean = true,
    val subtitle2Enabled: Boolean = true,
    val shaderSharpnessLevel: Int = 0,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val createdAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncVirtualEpisodeDto(
    val id: String,
    val movieId: String,
    val episodeNumber: Int,
    val title: String,
    val description: String = "",
    val coverUriOrUrl: String? = null,
    val startMs: Long,
    val endMs: Long,
    val lastPositionMs: Long = 0L,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null
)

@JsonClass(generateAdapter = true)
data class SyncCatalogVirtualEpisodeDto(
    val id: String,
    val profileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val mediaKey: String,
    val title: String = "",
    val episodeNumber: Int,
    val episodeTitle: String,
    val startMs: Long,
    val endMs: Long,
    val lastPositionMs: Long = 0L,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null,
    val segmentMinutes: Int,
    val totalDurationMs: Long,
    val updatedAt: Long = 0L
)

@JsonClass(generateAdapter = true)
data class SyncLibraryBundleDto(
    val courses: List<SyncCourseDto> = emptyList(),
    val lessons: List<SyncCourseLessonDto> = emptyList(),
    val stats: List<SyncCourseStatsDto> = emptyList(),
    val categories: List<SyncMovieCategoryDto> = emptyList(),
    val movies: List<SyncMovieDto> = emptyList(),
    val virtualEpisodes: List<SyncVirtualEpisodeDto> = emptyList(),
    val catalogVirtualEpisodes: List<SyncCatalogVirtualEpisodeDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SyncTelegramVfsFileDto(
    val fileId: String,
    val fileName: String,
    val totalSize: Long,
    val mimeType: String,
    val folderPath: String,
    val parentFolderId: String,
    val channelId: Long,
    val isChunked: Boolean,
    val chunkSize: Long,
    val isFolder: Boolean,
    val isStarred: Boolean,
    val isDeleted: Boolean,
    val firstMessageId: Long,
    val createdAt: Long,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
data class SyncTelegramVfsChunkDto(
    val fileId: String,
    val partIndex: Int,
    val messageId: Int,
    val tdMessageId: Long,
    val tdFileId: Int,
    val telegramFileId: String,
    val accessHash: Long,
    val fileReferenceBase64: String,
    val dcId: Int,
    val partSize: Long
)

@JsonClass(generateAdapter = true)
data class SyncTelegramBundleDto(
    val telegramApiId: Int = 0,
    val telegramApiHash: String = "",
    val telegramPhoneNumber: String = "",
    val telegramAccountName: String = "",
    val telegramUserId: Long = 0L,
    val telegramUsername: String = "",
    val telegramChannelId: Long = 0L,
    val telegramRootMessageId: Long = 0L,
    val telegramIndexMessageId: Long = 0L,
    val vfsFiles: List<SyncTelegramVfsFileDto> = emptyList(),
    val vfsChunks: List<SyncTelegramVfsChunkDto> = emptyList()
)

class FirebaseCloudSyncManager(
    private val context: Context,
    private val database: DriveDatabase,
    private val settingsStore: SettingsStore,
    private val logStore: TechLogStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private var debounceJob: Job? = null
    private var silentAttempted = false
    private val isExplicitlySignedOut = AtomicBoolean(false)
    private val isAuthInProgress = AtomicBoolean(false)

    private val auth: FirebaseAuth? by lazy { SafeFirebaseProvider.getAuth(context) }
    private val firestore: FirebaseFirestore? by lazy { SafeFirebaseProvider.getFirestore(context) }
    private val credentialManager: CredentialManager by lazy { CredentialManager.create(context) }

    private val moshi: Moshi by lazy { Moshi.Builder().build() }
    private val profileListAdapter by lazy {
        val type = Types.newParameterizedType(List::class.java, SyncProfileDto::class.java)
        moshi.adapter<List<SyncProfileDto>>(type)
    }
    private val archiveListAdapter by lazy {
        val type = Types.newParameterizedType(List::class.java, SyncArchiveDto::class.java)
        moshi.adapter<List<SyncArchiveDto>>(type)
    }
    private val progressBundleAdapter by lazy { moshi.adapter(SyncProgressBundleDto::class.java) }
    private val prefsAdapter by lazy { moshi.adapter(SyncPrefsDto::class.java) }
    private val libraryBundleAdapter by lazy { moshi.adapter(SyncLibraryBundleDto::class.java) }
    private val telegramBundleAdapter by lazy { moshi.adapter(SyncTelegramBundleDto::class.java) }

    private suspend fun cachedLockedUserFromStoreAsync(): GoogleAuthUser? {
        val settings = runCatching { withContext(Dispatchers.IO) { settingsStore.current() } }.getOrNull()
        return if (settings != null && settings.authSessionLocked && settings.authUserUid.isNotBlank()) {
            GoogleAuthUser(
                uid = settings.authUserUid,
                displayName = settings.authUserName.ifBlank {
                    settings.authUserEmail.substringBefore('@').ifBlank { "Kullanıcı" }
                },
                email = settings.authUserEmail,
                photoUrl = settings.authUserPhoto.takeIf { it.isNotBlank() }
            )
        } else {
            null
        }
    }

    private fun initialAuthUser(): GoogleAuthUser? {
        return auth?.currentUser?.toGoogleAuthUser()
    }

    private suspend fun persistSessionLock(user: GoogleAuthUser) {
        isExplicitlySignedOut.set(false)
        settingsStore.setAuthSessionLock(
            uid = user.uid,
            displayName = user.displayName,
            email = user.email,
            photoUrl = user.photoUrl
        )
    }

    private val _currentUser = MutableStateFlow(initialAuthUser())
    val currentUser: StateFlow<GoogleAuthUser?> = _currentUser.asStateFlow()

    private val _syncStatus = MutableStateFlow(CloudSyncStatus())
    val syncStatus: StateFlow<CloudSyncStatus> = _syncStatus.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val mapped = firebaseAuth.currentUser?.toGoogleAuthUser()
        if (mapped != null) {
            isExplicitlySignedOut.set(false)
            _currentUser.value = mapped
            scope.launch {
                persistSessionLock(mapped)
                restoreFromCloud(silent = true)
            }
        } else {
            scope.launch {
                val curSettings = runCatching { settingsStore.current() }.getOrNull()
                if (!isExplicitlySignedOut.get() && curSettings?.authSessionLocked == true && curSettings.authUserUid.isNotBlank()) {
                    if (_currentUser.value == null) {
                        _currentUser.value = GoogleAuthUser(
                            uid = curSettings.authUserUid,
                            displayName = curSettings.authUserName.ifBlank {
                                curSettings.authUserEmail.substringBefore('@').ifBlank { "Kullanıcı" }
                            },
                            email = curSettings.authUserEmail,
                            photoUrl = curSettings.authUserPhoto.takeIf { it.isNotBlank() }
                        )
                    }
                } else {
                    _currentUser.value = null
                }
            }
        }
    }

    init {
        val firebaseAuth = auth
        val active = firebaseAuth?.currentUser?.toGoogleAuthUser()
        if (active != null) {
            scope.launch { persistSessionLock(active) }
        } else {
            scope.launch {
                if (!isExplicitlySignedOut.get()) {
                    cachedLockedUserFromStoreAsync()?.let { cached ->
                        if (_currentUser.value == null && !isExplicitlySignedOut.get()) {
                            _currentUser.value = cached
                        }
                    }
                }
            }
        }
        firebaseAuth?.addAuthStateListener(authListener)
    }

    private fun resolveDefaultWebClientId(): String {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId == 0) return ""
        return runCatching { context.getString(resId) }.getOrDefault("")
    }

    fun clearAuthError() {
        _syncStatus.update { it.copy(error = null) }
    }

    suspend fun attemptSilentSignInIfNeeded(activity: Activity) {
        val firebaseAuth = auth ?: return
        if (silentAttempted || firebaseAuth.currentUser != null || isAuthInProgress.get()) return
        silentAttempted = true
        runCatching {
            val webClientId = resolveDefaultWebClientId()
            if (webClientId.isBlank()) return
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val result = credentialManager.getCredential(activity, request)
            val cred = result.credential
            if (cred is CustomCredential &&
                cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val idCred = GoogleIdTokenCredential.createFrom(cred.data)
                val firebaseCred = GoogleAuthProvider.getCredential(idCred.idToken, null)
                firebaseAuth.signInWithCredential(firebaseCred).await()
                val mapped = firebaseAuth.currentUser?.toGoogleAuthUser()
                if (mapped != null) {
                    persistSessionLock(mapped)
                    _currentUser.value = mapped
                    logStore.add("AUTH", "Google hesabı sessiz doğrulandı")
                }
            }
        }.onFailure { err ->
            if (err !is GetCredentialCancellationException && err !is NoCredentialException) {
                Log.d("CloudSync", "Silent sign-in skipped: ${err.message}")
            }
        }
    }

    private suspend fun signInLocallyWithEmail(
        cleanEmail: String,
        passwordHash: String,
        createIfMissingOnly: Boolean,
        requireMatchingExistingPassword: Boolean,
        logTagMessage: String
    ): Result<GoogleAuthUser> {
        val existing = settingsStore.getLocalAuthAccount(cleanEmail)
        if (requireMatchingExistingPassword &&
            existing != null &&
            existing.passwordHash.isNotEmpty() &&
            existing.passwordHash != passwordHash
        ) {
            val errMsg = "E-posta adresi veya şifre hatalı."
            _syncStatus.update { it.copy(isAuthBusy = false, error = errMsg) }
            return Result.failure(IllegalArgumentException(errMsg))
        }
        val account = settingsStore.upsertLocalAuthAccount(
            email = cleanEmail,
            passwordHash = passwordHash,
            createIfMissingOnly = createIfMissingOnly
        )
        val localUser = GoogleAuthUser(
            uid = account.uid,
            displayName = cleanEmail.substringBefore('@').ifBlank { "Kullanıcı" },
            email = account.email,
            photoUrl = null
        )
        persistSessionLock(localUser)
        _currentUser.value = localUser
        _syncStatus.update { it.copy(isAuthBusy = false, error = null) }
        logStore.add("AUTH", "$logTagMessage: ${localUser.email}")
        return Result.success(localUser)
    }

    private fun shouldFallbackToLocalAuth(e: Throwable): Boolean {
        if (e is TimeoutCancellationException || e is FirebaseNetworkException) return true
        val msg = buildString {
            var cur: Throwable? = e
            var depth = 0
            while (cur != null && depth < 6) {
                append(cur.javaClass.simpleName).append(' ')
                append(cur.message.orEmpty()).append(' ')
                cur = cur.cause
                depth++
            }
        }.uppercase()
        if (e is FirebaseAuthException) {
            val code = e.errorCode.uppercase()
            if (code.contains("OPERATION_NOT_ALLOWED") ||
                code.contains("CONFIGURATION_NOT_FOUND") ||
                code.contains("INTERNAL_ERROR") ||
                code.contains("NETWORK") ||
                code.contains("API_KEY") ||
                code.contains("APP_NOT_AUTHORIZED")
            ) {
                return true
            }
        }
        return msg.contains("CONFIGURATION_NOT_FOUND") ||
            msg.contains("OPERATION_NOT_ALLOWED") ||
            msg.contains("NETWORK") ||
            msg.contains("DEVELOPER_ERROR") ||
            msg.contains("API_NOT_CONNECTED") ||
            msg.contains("TIMEOUT")
    }

    suspend fun signInWithEmail(email: String, password: String): Result<GoogleAuthUser> =
        withContext(Dispatchers.IO) {
            val cleanEmail = email.trim()
            if (!LocalAuthCrypto.isValidEmail(cleanEmail) || password.length < 6) {
                val errMsg = "Geçerli bir e-posta ve en az 6 karakterli şifre girin."
                _syncStatus.update { it.copy(isAuthBusy = false, error = errMsg) }
                return@withContext Result.failure(IllegalArgumentException(errMsg))
            }
            _syncStatus.update { it.copy(isAuthBusy = true, error = null) }
            val passwordHash = LocalAuthCrypto.hashPassword(cleanEmail, password)
            val firebaseAuth = auth
            if (firebaseAuth == null) {
                return@withContext signInLocallyWithEmail(
                    cleanEmail = cleanEmail,
                    passwordHash = passwordHash,
                    createIfMissingOnly = false,
                    requireMatchingExistingPassword = true,
                    logTagMessage = "Yerel e-posta oturumu açıldı"
                )
            }
            try {
                withTimeout(10_000L) {
                    firebaseAuth.signInWithEmailAndPassword(cleanEmail, password).await()
                }
                val mapped = firebaseAuth.currentUser?.toGoogleAuthUser()
                    ?: throw IllegalStateException("Oturum açılamadı.")
                settingsStore.upsertLocalAuthAccount(cleanEmail, passwordHash)
                persistSessionLock(mapped)
                _currentUser.value = mapped
                runCatching { restoreFromCloud(silent = false) }
                _syncStatus.update { it.copy(isAuthBusy = false, error = null) }
                logStore.add("AUTH", "E-posta ile giriş yapıldı: ${mapped.email}")
                Result.success(mapped)
            } catch (e: Exception) {
                val localMatch = settingsStore.getLocalAuthAccount(cleanEmail)
                if (shouldFallbackToLocalAuth(e) ||
                    (localMatch != null && (localMatch.passwordHash.isEmpty() || localMatch.passwordHash == passwordHash))
                ) {
                    signInLocallyWithEmail(
                        cleanEmail = cleanEmail,
                        passwordHash = passwordHash,
                        createIfMissingOnly = false,
                        requireMatchingExistingPassword = true,
                        logTagMessage = "Yerel fallback ile giriş yapıldı"
                    )
                } else {
                    val msg = mapAuthExceptionToTurkish(e)
                    _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
                    Result.failure(IllegalStateException(msg, e))
                }
            }
        }

    suspend fun registerWithEmail(email: String, password: String): Result<GoogleAuthUser> =
        withContext(Dispatchers.IO) {
            val cleanEmail = email.trim()
            if (!LocalAuthCrypto.isValidEmail(cleanEmail)) {
                val errMsg = "Lütfen geçerli bir e-posta adresi girin."
                _syncStatus.update { it.copy(isAuthBusy = false, error = errMsg) }
                return@withContext Result.failure(IllegalArgumentException(errMsg))
            }
            if (password.length < 6) {
                val errMsg = "Şifre en az 6 karakter olmalıdır."
                _syncStatus.update { it.copy(isAuthBusy = false, error = errMsg) }
                return@withContext Result.failure(IllegalArgumentException(errMsg))
            }
            _syncStatus.update { it.copy(isAuthBusy = true, error = null) }
            val passwordHash = LocalAuthCrypto.hashPassword(cleanEmail, password)
            val firebaseAuth = auth
            if (firebaseAuth == null) {
                return@withContext signInLocallyWithEmail(
                    cleanEmail = cleanEmail,
                    passwordHash = passwordHash,
                    createIfMissingOnly = false,
                    requireMatchingExistingPassword = false,
                    logTagMessage = "Yerel hesap oluşturuldu"
                )
            }
            try {
                withTimeout(10_000L) {
                    firebaseAuth.createUserWithEmailAndPassword(cleanEmail, password).await()
                }
                val mapped = firebaseAuth.currentUser?.toGoogleAuthUser()
                    ?: throw IllegalStateException("Hesap oluşturulamadı.")
                settingsStore.upsertLocalAuthAccount(cleanEmail, passwordHash)
                persistSessionLock(mapped)
                _currentUser.value = mapped
                runCatching { restoreFromCloud(silent = false) }
                _syncStatus.update { it.copy(isAuthBusy = false, error = null) }
                logStore.add("AUTH", "Yeni hesap oluşturuldu: ${mapped.email}")
                Result.success(mapped)
            } catch (e: Exception) {
                if (shouldFallbackToLocalAuth(e)) {
                    signInLocallyWithEmail(
                        cleanEmail = cleanEmail,
                        passwordHash = passwordHash,
                        createIfMissingOnly = false,
                        requireMatchingExistingPassword = false,
                        logTagMessage = "Yerel fallback hesap oluşturuldu"
                    )
                } else {
                    val msg = mapAuthExceptionToTurkish(e)
                    _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
                    Result.failure(IllegalStateException(msg, e))
                }
            }
        }

    suspend fun quickSignInWithEmail(email: String): Result<GoogleAuthUser> =
        withContext(Dispatchers.IO) {
            val cleanEmail = email.trim()
            if (!LocalAuthCrypto.isValidEmail(cleanEmail)) {
                val errMsg = "Hızlı giriş için lütfen geçerli bir e-posta adresi girin."
                _syncStatus.update { it.copy(isAuthBusy = false, error = errMsg) }
                return@withContext Result.failure(IllegalArgumentException(errMsg))
            }
            _syncStatus.update { it.copy(isAuthBusy = true, error = null) }
            signInLocallyWithEmail(
                cleanEmail = cleanEmail,
                passwordHash = "",
                createIfMissingOnly = true,
                requireMatchingExistingPassword = false,
                logTagMessage = "E-posta ile hızlı giriş yapıldı"
            )
        }

    suspend fun sendPasswordResetEmail(email: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firebaseAuth = auth
            if (firebaseAuth == null) {
                val msg = "Bulut kimlik doğrulaması bu derlemede yapılandırılmamış. 'E-posta ile Hızlı Giriş' seçeneğini kullanabilirsiniz."
                _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
                return@withContext Result.failure(IllegalStateException(msg))
            }
            val cleanEmail = email.trim()
            if (!LocalAuthCrypto.isValidEmail(cleanEmail)) {
                val msg = "Şifre sıfırlama bağlantısı için önce geçerli bir e-posta adresi girin."
                _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
                return@withContext Result.failure(IllegalArgumentException(msg))
            }
            _syncStatus.update { it.copy(isAuthBusy = true, error = null) }
            try {
                firebaseAuth.sendPasswordResetEmail(cleanEmail).await()
                _syncStatus.update { it.copy(isAuthBusy = false, error = null) }
                logStore.add("AUTH", "Şifre sıfırlama e-postası gönderildi: $cleanEmail")
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = mapAuthExceptionToTurkish(e)
                _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
                Result.failure(IllegalStateException(msg, e))
            }
        }

    suspend fun signInWithGoogle(activity: Activity): Result<GoogleAuthUser> = withContext(Dispatchers.Main) {
        val firebaseAuth = auth
        if (firebaseAuth == null) {
            val msg = "Firebase yapılandırması (google-services.json) bu derlemede bulunamadı. Google ile giriş kullanılamıyor; aşağıdan e-posta veya 'E-posta ile Hızlı Giriş' ile devam edebilirsiniz."
            _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        val webClientId = resolveDefaultWebClientId()
        if (webClientId.isBlank()) {
            val msg = "Google Giriş Yapılandırma Kimliği (default_web_client_id) bulunamadı. Aşağıdan e-posta veya 'E-posta ile Hızlı Giriş' ile giriş yapabilirsiniz."
            _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
            return@withContext Result.failure(IllegalStateException(msg))
        }
        if (!isAuthInProgress.compareAndSet(false, true)) {
            return@withContext Result.failure(GetCredentialCancellationException("Oturum açma işlemi devam ediyor."))
        }
        _syncStatus.update { it.copy(isAuthBusy = true, error = null) }
        try {
            suspend fun signInWithCredentialResult(cred: androidx.credentials.Credential): GoogleAuthUser {
                if (cred is CustomCredential &&
                    cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val idCred = GoogleIdTokenCredential.createFrom(cred.data)
                    val firebaseCred = GoogleAuthProvider.getCredential(idCred.idToken, null)
                    firebaseAuth.signInWithCredential(firebaseCred).await()
                    return firebaseAuth.currentUser?.toGoogleAuthUser()
                        ?: throw IllegalStateException("Google oturumu açılamadı.")
                }
                throw IllegalStateException("Geçersiz kimlik bilgisi alındı.")
            }

            // 1. Primary: Native CredentialManager bottom sheet listing on-device Gmail accounts
            val mapped: GoogleAuthUser = try {
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(false)
                    .setServerClientId(webClientId)
                    .build()
                val primaryRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                val primaryResult = credentialManager.getCredential(activity, primaryRequest)
                signInWithCredentialResult(primaryResult.credential)
            } catch (cancel: GetCredentialCancellationException) {
                throw cancel
            } catch (primaryErr: Exception) {
                Log.w("CloudSync", "GetGoogleIdOption failed (${primaryErr.javaClass.simpleName}), trying native GetSignInWithGoogleOption: ${primaryErr.message}")
                // 2. Fallback: Native GetSignInWithGoogleOption bottom sheet (strictly native, never opens browser)
                val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(signInWithGoogleOption)
                    .build()
                val fallbackResult = credentialManager.getCredential(activity, fallbackRequest)
                signInWithCredentialResult(fallbackResult.credential)
            }

            persistSessionLock(mapped)
            _currentUser.value = mapped
            withContext(Dispatchers.IO) {
                runCatching { restoreFromCloud(silent = false) }
            }
            _syncStatus.update { it.copy(isAuthBusy = false, error = null) }
            logStore.add("AUTH", "Google ile giriş yapıldı: ${mapped.email}")
            return@withContext Result.success(mapped)
        } catch (cancel: GetCredentialCancellationException) {
            val cancelMsg = cancel.localizedMessage?.takeIf {
                it.contains("10") || it.contains("DEVELOPER_ERROR", ignoreCase = true)
            }
            if (cancelMsg != null) {
                val mappedMsg = mapAuthExceptionToTurkish(cancel)
                _syncStatus.update { it.copy(isAuthBusy = false, error = mappedMsg) }
                Result.failure(IllegalStateException(mappedMsg, cancel))
            } else {
                _syncStatus.update { it.copy(isAuthBusy = false, error = null) }
                Result.failure(cancel)
            }
        } catch (e: Exception) {
            val msg = mapAuthExceptionToTurkish(e)
            _syncStatus.update { it.copy(isAuthBusy = false, error = msg) }
            Result.failure(IllegalStateException(msg, e))
        } finally {
            isAuthInProgress.set(false)
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            isExplicitlySignedOut.set(true)
            debounceJob?.cancel()
            settingsStore.clearAuthSessionLock()
            runCatching { auth?.signOut() }
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }
            _currentUser.value = null
            _syncStatus.update { CloudSyncStatus() }
            logStore.add("AUTH", "Hesap çıkışı yapıldı")
        }
    }

    fun scheduleAutoBackup() {
        if (auth?.currentUser == null || firestore == null) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(1_800L)
            backupToCloudNow(silent = true)
        }
    }

    suspend fun backupToCloudNow(silent: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext Result.failure(
            IllegalStateException("Bulut veritabanı bu cihazda yapılandırılmamış.")
        )
        val uid = auth?.currentUser?.uid ?: return@withContext Result.failure(
            IllegalStateException("Bulut yedekleme için giriş yapın.")
        )
        syncMutex.withLock {
            _syncStatus.update { it.copy(isSyncing = true, error = null) }
            val statePath = "users/$uid/sync/state"
            try {
                // 1. State document (profiles, playback, archive, playlists, prefs)
                val profiles = database.profileDao().getAllProfiles().map {
                    SyncProfileDto(
                        id = it.id,
                        name = it.name,
                        avatarColorIndex = it.avatarColorIndex,
                        faceStyleIndex = it.faceStyleIndex,
                        pinHash = it.pinHash,
                        isChild = it.isChild,
                        sortOrder = it.sortOrder,
                        createdAt = it.createdAt
                    )
                }
                val playbacks = database.recentAndPlaybackDao().getAllPlaybackProgress().map {
                    SyncPlaybackDto(
                        recordKey = it.recordKey,
                        accountEmail = it.accountEmail,
                        fileId = it.fileId,
                        positionMs = it.positionMs,
                        durationMs = it.durationMs,
                        profileId = it.profileId,
                        updatedAt = it.updatedAt
                    )
                }
                val archives = database.movieDao().getAllWatchedArchive().map {
                    SyncArchiveDto(
                        id = it.id,
                        title = it.title,
                        posterUriOrUrl = it.posterUriOrUrl,
                        durationMinutes = it.durationMinutes,
                        overview = it.overview,
                        categoryName = it.categoryName,
                        profileId = it.profileId,
                        watchedAt = it.watchedAt
                    )
                }
                val insightsDao = database.userInsightsDao()
                val customPlaylists = insightsDao.getAllPlaylists().map {
                    SyncCustomPlaylistDto(
                        id = it.id,
                        profileId = it.profileId,
                        name = it.name,
                        isPreset = it.isPreset,
                        presetType = it.presetType,
                        sortOrder = it.sortOrder,
                        createdAt = it.createdAt,
                        updatedAt = it.updatedAt
                    )
                }
                val customPlaylistItems = insightsDao.getAllPlaylistItems().map {
                    SyncCustomPlaylistItemDto(
                        recordKey = it.recordKey,
                        playlistId = it.playlistId,
                        profileId = it.profileId,
                        itemKey = it.itemKey,
                        itemId = it.itemId,
                        mediaType = it.mediaType,
                        title = it.title,
                        posterUrl = it.posterUrl,
                        releaseInfo = it.releaseInfo,
                        imdbRating = it.imdbRating,
                        genresCsv = it.genresCsv,
                        castCsv = it.castCsv,
                        tagsCsv = it.tagsCsv,
                        sourceType = it.sourceType,
                        movieId = it.movieId,
                        addedAt = it.addedAt
                    )
                }
                val profileWeights = insightsDao.getAllWeights().map {
                    SyncPreferenceWeightDto(
                        recordKey = it.recordKey,
                        profileId = it.profileId,
                        weightType = it.weightType,
                        label = it.label,
                        score = it.score,
                        positiveEvents = it.positiveEvents,
                        negativeEvents = it.negativeEvents,
                        updatedAt = it.updatedAt
                    )
                }
                var progressJsonStr = progressBundleAdapter.toJson(
                    SyncProgressBundleDto(
                        playbackProgress = playbacks,
                        customPlaylists = customPlaylists,
                        customPlaylistItems = customPlaylistItems,
                        profileWeights = profileWeights
                    )
                )
                if (progressJsonStr.length > 290_000) {
                    progressJsonStr = progressBundleAdapter.toJson(
                        SyncProgressBundleDto(
                            playbackProgress = playbacks.take(150),
                            customPlaylists = customPlaylists,
                            customPlaylistItems = customPlaylistItems.take(250),
                            profileWeights = profileWeights.take(150)
                        )
                    )
                }

                val settings = settingsStore.current()
                val prefsDto = SyncPrefsDto(
                    activeProfileId = settings.activeProfileId,
                    catalogRowOrderCsv = settings.catalogRowOrderCsv,
                    preferredVideoQualityId = settings.preferredVideoQualityId,
                    themeMode = settings.themeMode.name,
                    subtitleFontSizeScale = settings.subtitleFontSizeScale,
                    audioEnhancementMode = settings.audioEnhancementMode.name
                )

                val statePayload = hashMapOf<String, Any>(
                    "ownerUid" to uid,
                    "profilesJson" to profileListAdapter.toJson(profiles).take(290_000),
                    "progressJson" to progressJsonStr.take(295_000),
                    "archiveJson" to archiveListAdapter.toJson(archives).take(290_000),
                    "prefsJson" to prefsAdapter.toJson(prefsDto).take(95_000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                val syncCol = db.collection("users").document(uid).collection("sync")
                syncCol.document("state").set(statePayload).await()

                // 2. Library document (courses, lessons, stats, categories, movies, virtual episodes, catalog virtual episodes)
                val courses = database.courseDao().getAllCourses().map {
                    SyncCourseDto(
                        id = it.id,
                        title = it.title,
                        description = it.description,
                        coverUriOrUrl = it.coverUriOrUrl,
                        accountEmail = it.accountEmail,
                        isCompleted = it.isCompleted,
                        createdAt = it.createdAt,
                        updatedAt = it.updatedAt
                    )
                }
                val lessons = database.courseDao().getAllLessons().map {
                    SyncCourseLessonDto(
                        id = it.id,
                        courseId = it.courseId,
                        title = it.title,
                        sourceType = it.sourceType,
                        driveFileId = it.driveFileId,
                        localUri = it.localUri,
                        accountEmail = it.accountEmail,
                        mimeType = it.mimeType,
                        thumbnailUrl = it.thumbnailUrl,
                        sortOrder = it.sortOrder,
                        lastPositionMs = it.lastPositionMs,
                        durationMs = it.durationMs,
                        isCompleted = it.isCompleted,
                        completedAt = it.completedAt
                    )
                }
                val stats = database.courseDao().getAllStats().map {
                    SyncCourseStatsDto(
                        dateKey = it.dateKey,
                        studySeconds = it.studySeconds,
                        lessonsCompletedCount = it.lessonsCompletedCount,
                        updatedAt = it.updatedAt
                    )
                }
                val categories = database.movieDao().getAllCategories().map {
                    SyncMovieCategoryDto(
                        id = it.id,
                        name = it.name,
                        sortOrder = it.sortOrder,
                        createdAt = it.createdAt
                    )
                }
                val rawMovies = database.movieDao().getAllMovies().map {
                    SyncMovieDto(
                        id = it.id,
                        title = it.title,
                        overview = it.overview,
                        categoryId = it.categoryId,
                        sourceType = it.sourceType,
                        driveFileId = it.driveFileId,
                        localUri = it.localUri,
                        accountEmail = it.accountEmail,
                        mimeType = it.mimeType,
                        posterUriOrUrl = it.posterUriOrUrl,
                        durationMs = it.durationMs,
                        lastPositionMs = it.lastPositionMs,
                        virtualEpisodeMinutes = it.virtualEpisodeMinutes,
                        subtitleVttContent = it.subtitleVttContent,
                        subtitleName = it.subtitleName,
                        subtitleOffsetY = it.subtitleOffsetY,
                        subtitleFontScale = it.subtitleFontScale,
                        subtitle2VttContent = it.subtitle2VttContent,
                        subtitle2Name = it.subtitle2Name,
                        subtitle2OffsetY = it.subtitle2OffsetY,
                        subtitle2FontScale = it.subtitle2FontScale,
                        subtitle1Enabled = it.subtitle1Enabled,
                        subtitle2Enabled = it.subtitle2Enabled,
                        shaderSharpnessLevel = it.shaderSharpnessLevel,
                        profileId = it.profileId,
                        createdAt = it.createdAt
                    )
                }
                val virtualEps = database.movieDao().getAllVirtualEpisodes().map {
                    SyncVirtualEpisodeDto(
                        id = it.id,
                        movieId = it.movieId,
                        episodeNumber = it.episodeNumber,
                        title = it.title,
                        description = it.description,
                        coverUriOrUrl = it.coverUriOrUrl,
                        startMs = it.startMs,
                        endMs = it.endMs,
                        lastPositionMs = it.lastPositionMs,
                        isWatched = it.isWatched,
                        watchedAt = it.watchedAt
                    )
                }
                val catalogVirtualEps = database.movieDao().getAllCatalogVirtualEpisodes().map {
                    SyncCatalogVirtualEpisodeDto(
                        id = it.id,
                        profileId = it.profileId,
                        mediaKey = it.mediaKey,
                        title = it.title,
                        episodeNumber = it.episodeNumber,
                        episodeTitle = it.episodeTitle,
                        startMs = it.startMs,
                        endMs = it.endMs,
                        lastPositionMs = it.lastPositionMs,
                        isWatched = it.isWatched,
                        watchedAt = it.watchedAt,
                        segmentMinutes = it.segmentMinutes,
                        totalDurationMs = it.totalDurationMs,
                        updatedAt = it.updatedAt
                    )
                }
                var libraryJson = libraryBundleAdapter.toJson(
                    SyncLibraryBundleDto(
                        courses = courses,
                        lessons = lessons,
                        stats = stats,
                        categories = categories,
                        movies = rawMovies,
                        virtualEpisodes = virtualEps,
                        catalogVirtualEpisodes = catalogVirtualEps
                    )
                )
                if (libraryJson.length > 290_000) {
                    libraryJson = libraryBundleAdapter.toJson(
                        SyncLibraryBundleDto(
                            courses = courses,
                            lessons = lessons,
                            stats = stats,
                            categories = categories,
                            movies = rawMovies.map { it.copy(subtitleVttContent = null, subtitle2VttContent = null) },
                            virtualEpisodes = virtualEps,
                            catalogVirtualEpisodes = catalogVirtualEps
                        )
                    )
                }
                if (libraryJson.length <= 300_000) {
                    syncCol.document("library").set(
                        hashMapOf(
                            "ownerUid" to uid,
                            "payloadJson" to libraryJson,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }

                // 3. Telegram credentials/session & VFS index document
                val vfsFiles = database.telegramVfsDao().getAllFilesSnapshot().map {
                    SyncTelegramVfsFileDto(
                        fileId = it.fileId,
                        fileName = it.fileName,
                        totalSize = it.totalSize,
                        mimeType = it.mimeType,
                        folderPath = it.folderPath,
                        parentFolderId = it.parentFolderId,
                        channelId = it.channelId,
                        isChunked = it.isChunked,
                        chunkSize = it.chunkSize,
                        isFolder = it.isFolder,
                        isStarred = it.isStarred,
                        isDeleted = it.isDeleted,
                        firstMessageId = it.firstMessageId,
                        createdAt = it.createdAt,
                        updatedAt = it.updatedAt
                    )
                }
                val vfsChunks = database.telegramVfsDao().getAllChunksSnapshot().map {
                    SyncTelegramVfsChunkDto(
                        fileId = it.fileId,
                        partIndex = it.partIndex,
                        messageId = it.messageId,
                        tdMessageId = it.tdMessageId,
                        tdFileId = it.tdFileId,
                        telegramFileId = it.telegramFileId,
                        accessHash = it.accessHash,
                        fileReferenceBase64 = it.fileReferenceBase64,
                        dcId = it.dcId,
                        partSize = it.partSize
                    )
                }
                var tgJson = telegramBundleAdapter.toJson(
                    SyncTelegramBundleDto(
                        telegramApiId = settings.telegramApiId,
                        telegramApiHash = settings.telegramApiHash,
                        telegramPhoneNumber = settings.telegramPhoneNumber,
                        telegramAccountName = settings.telegramAccountName,
                        telegramUserId = settings.telegramUserId,
                        telegramUsername = settings.telegramUsername,
                        telegramChannelId = settings.telegramChannelId,
                        telegramRootMessageId = settings.telegramRootMessageId,
                        telegramIndexMessageId = settings.telegramIndexMessageId,
                        vfsFiles = vfsFiles,
                        vfsChunks = vfsChunks
                    )
                )
                if (tgJson.length > 290_000) {
                    tgJson = telegramBundleAdapter.toJson(
                        SyncTelegramBundleDto(
                            telegramApiId = settings.telegramApiId,
                            telegramApiHash = settings.telegramApiHash,
                            telegramPhoneNumber = settings.telegramPhoneNumber,
                            telegramAccountName = settings.telegramAccountName,
                            telegramUserId = settings.telegramUserId,
                            telegramUsername = settings.telegramUsername,
                            telegramChannelId = settings.telegramChannelId,
                            telegramRootMessageId = settings.telegramRootMessageId,
                            telegramIndexMessageId = settings.telegramIndexMessageId,
                            vfsFiles = vfsFiles,
                            vfsChunks = emptyList()
                        )
                    )
                }
                if (tgJson.length <= 300_000) {
                    syncCol.document("telegram").set(
                        hashMapOf(
                            "ownerUid" to uid,
                            "payloadJson" to tgJson,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }

                val now = System.currentTimeMillis()
                _syncStatus.update { it.copy(isSyncing = false, lastSyncedAtMs = now, error = null) }
                if (!silent) {
                    logStore.add("SYNC", "Tüm profiller, kurslar, filmler, listeler ve Telegram oturumu buluta yedeklendi")
                }
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.WRITE, statePath)
                _syncStatus.update { it.copy(isSyncing = false, error = if (silent) null else msg) }
                Result.failure(e)
            }
        }
    }

    suspend fun restoreFromCloud(silent: Boolean = false): Result<Boolean> = withContext(Dispatchers.IO) {
        val db = firestore ?: return@withContext Result.failure(
            IllegalStateException("Bulut veritabanı bu cihazda yapılandırılmamış.")
        )
        val uid = auth?.currentUser?.uid ?: return@withContext Result.failure(
            IllegalStateException("Oturum açık değil.")
        )
        syncMutex.withLock {
            _syncStatus.update { it.copy(isSyncing = true, error = null) }
            val statePath = "users/$uid/sync/state"
            try {
                val syncCol = db.collection("users").document(uid).collection("sync")
                val stateSnap = syncCol.document("state").get().await()
                val librarySnap = runCatching { syncCol.document("library").get().await() }.getOrNull()
                val telegramSnap = runCatching { syncCol.document("telegram").get().await() }.getOrNull()

                if (!stateSnap.exists() &&
                    librarySnap?.exists() != true &&
                    telegramSnap?.exists() != true
                ) {
                    _syncStatus.update { it.copy(isSyncing = false, error = null) }
                    scope.launch { backupToCloudNow(silent = true) }
                    return@withContext Result.success(false)
                }

                // 1. Merge 'state' (newest updatedAt wins per recordKey)
                if (stateSnap.exists()) {
                    val profilesJson = stateSnap.getString("profilesJson").orEmpty()
                    val progressJson = stateSnap.getString("progressJson").orEmpty()
                    val archiveJson = stateSnap.getString("archiveJson").orEmpty()
                    val prefsJson = stateSnap.getString("prefsJson").orEmpty()

                    val starterIds = setOf(
                        "profile_default_1",
                        "profile_default_2",
                        "profile_default_3",
                        "profile_default_4"
                    )
                    val remoteProfiles = runCatching {
                        if (profilesJson.isBlank()) emptyList() else profileListAdapter.fromJson(profilesJson).orEmpty()
                    }.getOrDefault(emptyList()).filterNot { dto ->
                        dto.id in starterIds || dto.name.trim().equals("ahmet", ignoreCase = true)
                    }

                    database.profileDao().purgeStarterAndDefaultProfiles()

                    if (remoteProfiles.isNotEmpty()) {
                        val localById = database.profileDao().getAllProfiles().associateBy { it.id }
                        val merged = LinkedHashMap<String, ProfileEntity>()
                        localById.forEach { (id, p) -> merged[id] = p }
                        remoteProfiles.forEach { dto ->
                            val entity = ProfileEntity(
                                id = dto.id,
                                name = dto.name,
                                avatarColorIndex = dto.avatarColorIndex,
                                faceStyleIndex = dto.faceStyleIndex,
                                pinHash = dto.pinHash,
                                isChild = dto.isChild,
                                sortOrder = dto.sortOrder,
                                createdAt = dto.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                            )
                            val local = merged[dto.id]
                            if (local == null || entity.createdAt >= local.createdAt) {
                                merged[dto.id] = entity
                            }
                        }
                        database.profileDao().upsertProfiles(merged.values.take(ProfileConstraints.MAX_PROFILES))
                    }

                    val progressBundle = runCatching {
                        if (progressJson.isBlank()) null else progressBundleAdapter.fromJson(progressJson)
                    }.getOrNull()
                    if (progressBundle != null) {
                        val localPb = database.recentAndPlaybackDao().getAllPlaybackProgress().associateBy { it.recordKey }
                        val pbToUpsert = progressBundle.playbackProgress.mapNotNull { dto ->
                            val local = localPb[dto.recordKey]
                            if (local == null || dto.updatedAt >= local.updatedAt) {
                                PlaybackProgressEntity(
                                    recordKey = dto.recordKey,
                                    accountEmail = dto.accountEmail,
                                    fileId = dto.fileId,
                                    positionMs = dto.positionMs,
                                    durationMs = dto.durationMs,
                                    profileId = dto.profileId,
                                    updatedAt = dto.updatedAt
                                )
                            } else null
                        }
                        if (pbToUpsert.isNotEmpty()) {
                            database.recentAndPlaybackDao().upsertPlaybackProgressAll(pbToUpsert)
                        }

                        val insightsDao = database.userInsightsDao()
                        val localPlaylists = insightsDao.getAllPlaylists().associateBy { it.id }
                        val plToUpsert = progressBundle.customPlaylists.mapNotNull { dto ->
                            val local = localPlaylists[dto.id]
                            if (local == null || dto.updatedAt >= local.updatedAt) {
                                CustomPlaylistEntity(
                                    id = dto.id,
                                    profileId = dto.profileId,
                                    name = dto.name,
                                    isPreset = dto.isPreset,
                                    presetType = dto.presetType,
                                    sortOrder = dto.sortOrder,
                                    createdAt = dto.createdAt,
                                    updatedAt = dto.updatedAt
                                )
                            } else null
                        }
                        if (plToUpsert.isNotEmpty()) insightsDao.upsertPlaylists(plToUpsert)

                        val localPlItems = insightsDao.getAllPlaylistItems().associateBy { it.recordKey }
                        val plItemsToUpsert = progressBundle.customPlaylistItems.mapNotNull { dto ->
                            val local = localPlItems[dto.recordKey]
                            if (local == null || dto.addedAt >= local.addedAt) {
                                CustomPlaylistItemEntity(
                                    recordKey = dto.recordKey,
                                    playlistId = dto.playlistId,
                                    profileId = dto.profileId,
                                    itemKey = dto.itemKey,
                                    itemId = dto.itemId,
                                    mediaType = dto.mediaType,
                                    title = dto.title,
                                    posterUrl = dto.posterUrl,
                                    releaseInfo = dto.releaseInfo,
                                    imdbRating = dto.imdbRating,
                                    genresCsv = dto.genresCsv,
                                    castCsv = dto.castCsv,
                                    tagsCsv = dto.tagsCsv,
                                    sourceType = dto.sourceType,
                                    movieId = dto.movieId,
                                    addedAt = dto.addedAt
                                )
                            } else null
                        }
                        if (plItemsToUpsert.isNotEmpty()) insightsDao.upsertPlaylistItems(plItemsToUpsert)

                        val localWeights = insightsDao.getAllWeights().associateBy { it.recordKey }
                        val weightsToUpsert = progressBundle.profileWeights.mapNotNull { dto ->
                            val local = localWeights[dto.recordKey]
                            if (local == null || dto.updatedAt >= local.updatedAt) {
                                ProfilePreferenceWeightEntity(
                                    recordKey = dto.recordKey,
                                    profileId = dto.profileId,
                                    weightType = dto.weightType,
                                    label = dto.label,
                                    score = dto.score,
                                    positiveEvents = dto.positiveEvents,
                                    negativeEvents = dto.negativeEvents,
                                    updatedAt = dto.updatedAt
                                )
                            } else null
                        }
                        if (weightsToUpsert.isNotEmpty()) insightsDao.upsertWeights(weightsToUpsert)
                    }

                    val remoteArchives = runCatching {
                        if (archiveJson.isBlank()) emptyList() else archiveListAdapter.fromJson(archiveJson).orEmpty()
                    }.getOrDefault(emptyList())
                    if (remoteArchives.isNotEmpty()) {
                        val localArchives = database.movieDao().getAllWatchedArchive().associateBy { it.id }
                        val archivesToUpsert = remoteArchives.mapNotNull { dto ->
                            val local = localArchives[dto.id]
                            if (local == null || dto.watchedAt >= local.watchedAt) {
                                WatchedArchiveEntity(
                                    id = dto.id,
                                    title = dto.title,
                                    posterUriOrUrl = dto.posterUriOrUrl,
                                    durationMinutes = dto.durationMinutes,
                                    overview = dto.overview,
                                    categoryName = dto.categoryName,
                                    profileId = dto.profileId,
                                    watchedAt = dto.watchedAt
                                )
                            } else null
                        }
                        if (archivesToUpsert.isNotEmpty()) {
                            database.movieDao().upsertWatchedArchiveAll(archivesToUpsert)
                        }
                    }

                    val remotePrefs = runCatching {
                        if (prefsJson.isBlank()) null else prefsAdapter.fromJson(prefsJson)
                    }.getOrNull()
                    if (remotePrefs != null) {
                        val cur = settingsStore.current()
                        val merged = cur.copy(
                            activeProfileId = remotePrefs.activeProfileId.ifBlank { cur.activeProfileId },
                            catalogRowOrderCsv = remotePrefs.catalogRowOrderCsv.ifBlank { cur.catalogRowOrderCsv },
                            preferredVideoQualityId = remotePrefs.preferredVideoQualityId.ifBlank { cur.preferredVideoQualityId },
                            themeMode = AppThemeMode.AMOLED,
                            subtitleFontSizeScale = remotePrefs.subtitleFontSizeScale.coerceIn(0.75f, 1.75f),
                            audioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS
                        )
                        settingsStore.restoreFromBackup(merged)
                    }
                }

                // 2. Merge 'library'
                val libPayloadStr = librarySnap?.takeIf { it.exists() }?.getString("payloadJson").orEmpty()
                if (libPayloadStr.isNotBlank()) {
                    val lib = runCatching { libraryBundleAdapter.fromJson(libPayloadStr) }.getOrNull()
                    if (lib != null) {
                        val courseDao = database.courseDao()
                        val movieDao = database.movieDao()

                        val localCourses = courseDao.getAllCourses().associateBy { it.id }
                        val coursesToUpsert = lib.courses.mapNotNull { dto ->
                            val local = localCourses[dto.id]
                            if (local == null || dto.updatedAt >= local.updatedAt) {
                                CourseEntity(
                                    id = dto.id,
                                    title = dto.title,
                                    description = dto.description,
                                    coverUriOrUrl = dto.coverUriOrUrl,
                                    accountEmail = dto.accountEmail,
                                    isCompleted = dto.isCompleted,
                                    createdAt = dto.createdAt,
                                    updatedAt = dto.updatedAt
                                )
                            } else null
                        }
                        if (coursesToUpsert.isNotEmpty()) courseDao.upsertCourses(coursesToUpsert)

                        val localLessons = courseDao.getAllLessons().associateBy { it.id }
                        val lessonsToUpsert = lib.lessons.mapNotNull { dto ->
                            val local = localLessons[dto.id]
                            val remoteCompletedTs = dto.completedAt ?: 0L
                            val localCompletedTs = local?.completedAt ?: 0L
                            val shouldTakeRemote = when {
                                local == null -> true
                                remoteCompletedTs > localCompletedTs -> true
                                remoteCompletedTs == localCompletedTs && dto.lastPositionMs >= local.lastPositionMs -> true
                                else -> false
                            }
                            if (shouldTakeRemote) {
                                CourseLessonEntity(
                                    id = dto.id,
                                    courseId = dto.courseId,
                                    title = dto.title,
                                    sourceType = dto.sourceType,
                                    driveFileId = dto.driveFileId,
                                    localUri = dto.localUri,
                                    accountEmail = dto.accountEmail,
                                    mimeType = dto.mimeType,
                                    thumbnailUrl = dto.thumbnailUrl,
                                    sortOrder = dto.sortOrder,
                                    lastPositionMs = maxOf(dto.lastPositionMs, local?.lastPositionMs ?: 0L),
                                    durationMs = maxOf(dto.durationMs, local?.durationMs ?: 0L),
                                    isCompleted = dto.isCompleted || (local?.isCompleted == true),
                                    completedAt = dto.completedAt ?: local?.completedAt
                                )
                            } else null
                        }
                        if (lessonsToUpsert.isNotEmpty()) courseDao.upsertLessons(lessonsToUpsert)

                        val localStats = courseDao.getAllStats().associateBy { it.dateKey }
                        val statsToUpsert = lib.stats.mapNotNull { dto ->
                            val local = localStats[dto.dateKey]
                            if (local == null || dto.updatedAt >= local.updatedAt) {
                                CourseStatsEntity(
                                    dateKey = dto.dateKey,
                                    studySeconds = maxOf(dto.studySeconds, local?.studySeconds ?: 0L),
                                    lessonsCompletedCount = maxOf(dto.lessonsCompletedCount, local?.lessonsCompletedCount ?: 0),
                                    updatedAt = maxOf(dto.updatedAt, local?.updatedAt ?: 0L)
                                )
                            } else null
                        }
                        if (statsToUpsert.isNotEmpty()) courseDao.upsertStatsAll(statsToUpsert)

                        val localCats = movieDao.getAllCategories().associateBy { it.id }
                        val catsToUpsert = lib.categories.mapNotNull { dto ->
                            val local = localCats[dto.id]
                            if (local == null || dto.createdAt >= local.createdAt) {
                                MovieCategoryEntity(
                                    id = dto.id,
                                    name = dto.name,
                                    sortOrder = dto.sortOrder,
                                    createdAt = dto.createdAt
                                )
                            } else null
                        }
                        if (catsToUpsert.isNotEmpty()) movieDao.upsertCategories(catsToUpsert)

                        val localMovies = movieDao.getAllMovies().associateBy { it.id }
                        val moviesToUpsert = lib.movies.mapNotNull { dto ->
                            val local = localMovies[dto.id]
                            if (local == null || dto.createdAt >= local.createdAt) {
                                MovieEntity(
                                    id = dto.id,
                                    title = dto.title,
                                    overview = dto.overview,
                                    categoryId = dto.categoryId,
                                    sourceType = dto.sourceType,
                                    driveFileId = dto.driveFileId,
                                    localUri = dto.localUri,
                                    accountEmail = dto.accountEmail,
                                    mimeType = dto.mimeType,
                                    posterUriOrUrl = dto.posterUriOrUrl,
                                    durationMs = maxOf(dto.durationMs, local?.durationMs ?: 0L),
                                    lastPositionMs = maxOf(dto.lastPositionMs, local?.lastPositionMs ?: 0L),
                                    virtualEpisodeMinutes = dto.virtualEpisodeMinutes,
                                    subtitleVttContent = dto.subtitleVttContent ?: local?.subtitleVttContent,
                                    subtitleName = dto.subtitleName ?: local?.subtitleName,
                                    subtitleOffsetY = dto.subtitleOffsetY,
                                    subtitleFontScale = dto.subtitleFontScale,
                                    subtitle2VttContent = dto.subtitle2VttContent ?: local?.subtitle2VttContent,
                                    subtitle2Name = dto.subtitle2Name ?: local?.subtitle2Name,
                                    subtitle2OffsetY = dto.subtitle2OffsetY,
                                    subtitle2FontScale = dto.subtitle2FontScale,
                                    subtitle1Enabled = dto.subtitle1Enabled,
                                    subtitle2Enabled = dto.subtitle2Enabled,
                                    shaderSharpnessLevel = dto.shaderSharpnessLevel,
                                    profileId = dto.profileId,
                                    createdAt = dto.createdAt
                                )
                            } else null
                        }
                        if (moviesToUpsert.isNotEmpty()) movieDao.upsertMovies(moviesToUpsert)

                        val moviesByIdAfterPull = movieDao.getAllMovies().associateBy { it.id }
                        var normalizedLegacyCloudTitles = false
                        val localVeps = movieDao.getAllVirtualEpisodes().associateBy { it.id }
                        val vepsToUpsert = lib.virtualEpisodes.map { dto ->
                            val local = localVeps[dto.id]
                            val parentMovieTitle = moviesByIdAfterPull[dto.movieId]?.title?.trim().orEmpty()
                            val resolvedEpTitle = if (
                                parentMovieTitle.isNotEmpty() &&
                                com.telegramplus.data.repository.MovieRepository.isLegacyAutoEpisodeTitle(dto.title)
                            ) {
                                normalizedLegacyCloudTitles = true
                                parentMovieTitle
                            } else {
                                dto.title
                            }
                            VirtualEpisodeEntity(
                                id = dto.id,
                                movieId = dto.movieId,
                                episodeNumber = dto.episodeNumber,
                                title = resolvedEpTitle,
                                description = dto.description,
                                coverUriOrUrl = dto.coverUriOrUrl ?: local?.coverUriOrUrl,
                                startMs = dto.startMs,
                                endMs = dto.endMs,
                                lastPositionMs = maxOf(dto.lastPositionMs, local?.lastPositionMs ?: 0L),
                                isWatched = dto.isWatched || (local?.isWatched == true),
                                watchedAt = dto.watchedAt ?: local?.watchedAt
                            )
                        }
                        if (vepsToUpsert.isNotEmpty()) movieDao.upsertVirtualEpisodes(vepsToUpsert)

                        val localCatVeps = movieDao.getAllCatalogVirtualEpisodes().associateBy { it.id }
                        val catVepsToUpsert = lib.catalogVirtualEpisodes.mapNotNull { dto ->
                            val local = localCatVeps[dto.id]
                            if (local == null || dto.updatedAt >= local.updatedAt) {
                                val parentCatTitle = dto.title.trim()
                                val resolvedCatEpTitle = if (
                                    parentCatTitle.isNotEmpty() &&
                                    com.telegramplus.data.repository.MovieRepository.isLegacyAutoEpisodeTitle(dto.episodeTitle)
                                ) {
                                    normalizedLegacyCloudTitles = true
                                    parentCatTitle
                                } else {
                                    dto.episodeTitle
                                }
                                CatalogVirtualEpisodeEntity(
                                    id = dto.id,
                                    profileId = dto.profileId,
                                    mediaKey = dto.mediaKey,
                                    title = dto.title,
                                    episodeNumber = dto.episodeNumber,
                                    episodeTitle = resolvedCatEpTitle,
                                    startMs = dto.startMs,
                                    endMs = dto.endMs,
                                    lastPositionMs = dto.lastPositionMs,
                                    isWatched = dto.isWatched,
                                    watchedAt = dto.watchedAt,
                                    segmentMinutes = dto.segmentMinutes,
                                    totalDurationMs = dto.totalDurationMs,
                                    updatedAt = dto.updatedAt
                                )
                            } else null
                        }
                        if (catVepsToUpsert.isNotEmpty()) movieDao.upsertCatalogVirtualEpisodes(catVepsToUpsert)
                        if (normalizedLegacyCloudTitles) {
                            scheduleAutoBackup()
                        }
                    }
                }

                // 3. Merge 'telegram'
                val tgPayloadStr = telegramSnap?.takeIf { it.exists() }?.getString("payloadJson").orEmpty()
                if (tgPayloadStr.isNotBlank()) {
                    val tg = runCatching { telegramBundleAdapter.fromJson(tgPayloadStr) }.getOrNull()
                    if (tg != null) {
                        val cur = settingsStore.current()
                        if ((!cur.isTelegramConnected && tg.telegramUserId != 0L) ||
                            (cur.telegramApiHash.isBlank() && tg.telegramApiHash.isNotBlank()) ||
                            (cur.telegramChannelId == 0L && tg.telegramChannelId != 0L)
                        ) {
                            settingsStore.restoreFromBackup(
                                cur.copy(
                                    telegramApiId = if (cur.telegramApiId == 0) tg.telegramApiId else cur.telegramApiId,
                                    telegramApiHash = cur.telegramApiHash.ifBlank { tg.telegramApiHash },
                                    telegramPhoneNumber = cur.telegramPhoneNumber.ifBlank { tg.telegramPhoneNumber },
                                    telegramAccountName = cur.telegramAccountName.ifBlank { tg.telegramAccountName },
                                    telegramUserId = if (cur.telegramUserId == 0L) tg.telegramUserId else cur.telegramUserId,
                                    telegramUsername = cur.telegramUsername.ifBlank { tg.telegramUsername },
                                    telegramChannelId = if (cur.telegramChannelId == 0L) tg.telegramChannelId else cur.telegramChannelId,
                                    telegramRootMessageId = if (cur.telegramRootMessageId == 0L) tg.telegramRootMessageId else cur.telegramRootMessageId,
                                    telegramIndexMessageId = if (cur.telegramIndexMessageId == 0L) tg.telegramIndexMessageId else cur.telegramIndexMessageId
                                )
                            )
                        }

                        if (tg.vfsFiles.isNotEmpty()) {
                            val localFiles = database.telegramVfsDao().getAllFilesSnapshot().associateBy { it.fileId }
                            val filesToUpsert = tg.vfsFiles.mapNotNull { dto ->
                                val local = localFiles[dto.fileId]
                                if (local == null || dto.updatedAt >= local.updatedAt) {
                                    TelegramVfsFileEntity(
                                        fileId = dto.fileId,
                                        fileName = dto.fileName,
                                        totalSize = dto.totalSize,
                                        mimeType = dto.mimeType,
                                        folderPath = dto.folderPath,
                                        parentFolderId = dto.parentFolderId,
                                        channelId = dto.channelId,
                                        isChunked = dto.isChunked,
                                        chunkSize = dto.chunkSize,
                                        isFolder = dto.isFolder,
                                        isStarred = dto.isStarred,
                                        isDeleted = dto.isDeleted,
                                        firstMessageId = dto.firstMessageId,
                                        createdAt = dto.createdAt,
                                        updatedAt = dto.updatedAt
                                    )
                                } else null
                            }
                            if (filesToUpsert.isNotEmpty()) {
                                database.telegramVfsDao().upsertFiles(filesToUpsert)
                            }
                        }

                        if (tg.vfsChunks.isNotEmpty()) {
                            val localChunks = database.telegramVfsDao().getAllChunksSnapshot()
                                .associateBy { it.fileId to it.partIndex }
                            val chunksToUpsert = tg.vfsChunks.mapNotNull { dto ->
                                if (!localChunks.containsKey(dto.fileId to dto.partIndex)) {
                                    TelegramVfsChunkEntity(
                                        fileId = dto.fileId,
                                        partIndex = dto.partIndex,
                                        messageId = dto.messageId,
                                        tdMessageId = dto.tdMessageId,
                                        tdFileId = dto.tdFileId,
                                        telegramFileId = dto.telegramFileId,
                                        accessHash = dto.accessHash,
                                        fileReferenceBase64 = dto.fileReferenceBase64,
                                        dcId = dto.dcId,
                                        partSize = dto.partSize
                                    )
                                } else null
                            }
                            if (chunksToUpsert.isNotEmpty()) {
                                database.telegramVfsDao().insertChunks(chunksToUpsert)
                            }
                        }
                    }
                }

                val now = System.currentTimeMillis()
                _syncStatus.update { it.copy(isSyncing = false, lastSyncedAtMs = now, error = null) }
                if (!silent) {
                    logStore.add("SYNC", "Bulut verileri başarıyla birleştirilip eşitlendi")
                }
                Result.success(true)
            } catch (e: Exception) {
                val msg = FirebaseErrorUtils.handleFirestoreError(e, OperationType.GET, statePath)
                _syncStatus.update { it.copy(isSyncing = false, error = if (silent) null else msg) }
                Result.failure(e)
            }
        }
    }

    private fun mapAuthExceptionToTurkish(e: Exception): String {
        val fullDetail = buildString {
            var cur: Throwable? = e
            var depth = 0
            while (cur != null && depth < 6) {
                append(cur.javaClass.simpleName).append(": ")
                append(cur.message.orEmpty()).append(' ')
                cur = cur.cause
                depth++
            }
        }
        val upper = fullDetail.uppercase()
        if (upper.contains("DEVELOPER_ERROR") ||
            upper.contains("STATUS CODE: 10") ||
            upper.contains("10:") ||
            upper.contains("SHA-1") ||
            upper.contains("SHA1") ||
            upper.contains("FINGERPRINT")
        ) {
            return "Google Giriş yapılandırma hatası (DEVELOPER_ERROR / SHA-1 uyuşmazlığı). Bu derleme imzası Firebase konsolunda tanımlı değil; aşağıdan e-posta ile giriş yapabilirsiniz."
        }
        return when (e) {
            is FirebaseAuthInvalidUserException -> "Bu e-posta adresine kayıtlı bir hesap bulunamadı."
            is FirebaseAuthInvalidCredentialsException -> "E-posta adresi veya şifre hatalı."
            is FirebaseAuthUserCollisionException -> "Bu e-posta adresi ile zaten kayıtlı bir hesap var."
            is FirebaseAuthWeakPasswordException -> "Şifre çok zayıf. Lütfen en az 6 karakter girin."
            is FirebaseNetworkException -> "İnternet bağlantısı veya Firebase sunucusuna ulaşılamadı."
            is NoCredentialException -> "Cihazda oturum açmaya uygun Google hesabı bulunamadı. Aşağıdan e-posta veya 'E-posta ile Hızlı Giriş' ile devam edebilirsiniz."
            is GetCredentialProviderConfigurationException,
            is GetCredentialUnsupportedException -> "Google Giriş sağlayıcısı bu cihazda veya derlemede yapılandırılmamış. Lütfen e-posta ile giriş yapın."
            is GetCredentialException -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Google Kimlik Yöneticisi başlatılamadı. Lütfen e-posta ile giriş yapın."
            is FirebaseAuthException -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Kimlik doğrulama başarısız oldu."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Giriş işlemi tamamlanamadı."
        }
    }

    private fun FirebaseUser.toGoogleAuthUser(): GoogleAuthUser {
        return GoogleAuthUser(
            uid = uid,
            displayName = displayName?.takeIf { it.isNotBlank() } ?: email.orEmpty().substringBefore('@').ifBlank { "Kullanıcı" },
            email = email.orEmpty(),
            photoUrl = photoUrl?.toString()
        )
    }
}
