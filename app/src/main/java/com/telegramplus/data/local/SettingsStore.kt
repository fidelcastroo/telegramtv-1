package com.telegramplus.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.telegramTvPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "drive_settings")

@Immutable
data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.AMOLED,
    val isGridView: Boolean = true,
    val sortOrder: MediaSortOrder = MediaSortOrder.MODIFIED_DESC,
    val http1TurboMode: Boolean = true,
    val maxConcurrentUploads: Int = 1,
    val maxConcurrentDownloads: Int = 2,
    val subtitleFontSizeScale: Float = 1.0f,
    val audioEnhancementMode: AudioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS,
    val keepWakeLock: Boolean = true,
    val keepWifiHighPerf: Boolean = true,
    val telegramApiId: Int = 0,
    val telegramApiHash: String = "",
    val telegramPhoneNumber: String = "",
    val telegramAccountName: String = "",
    val telegramUserId: Long = 0L,
    val telegramUsername: String = "",
    val telegramChannelId: Long = 0L,
    val telegramChannelTitle: String = "",
    val telegramRootMessageId: Long = 0L,
    val telegramIndexMessageId: Long = 0L,
    val activeProfileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val catalogRowOrderCsv: String = "",
    val preferredVideoQualityId: String = "auto",
    val authSessionLocked: Boolean = false,
    val authUserUid: String = "",
    val authUserName: String = "",
    val authUserEmail: String = "",
    val authUserPhoto: String = "",
    val purgedStarterProfilesV1: Boolean = false,
    val syncedVirtualEpisodeTitlesV401: Boolean = false
) {
    val isTelegramConnected: Boolean
        get() = telegramUserId != 0L && telegramAccountName.isNotBlank()

    val catalogRowOrder: List<String>
        get() = catalogRowOrderCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() }
}

class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val HTTP1_TURBO_MODE = booleanPreferencesKey("http1_turbo_mode")
        val MAX_CONCURRENT_UPLOADS = intPreferencesKey("max_concurrent_uploads")
        val MAX_CONCURRENT_DOWNLOADS = intPreferencesKey("max_concurrent_downloads")
        val SUBTITLE_FONT_SIZE_SCALE = floatPreferencesKey("subtitle_font_size_scale")
        val AUDIO_ENHANCEMENT_MODE = stringPreferencesKey("audio_enhancement_mode")
        val KEEP_WAKE_LOCK = booleanPreferencesKey("keep_wake_lock")
        val KEEP_WIFI_HIGH_PERF = booleanPreferencesKey("keep_wifi_high_perf")
        val TELEGRAM_API_ID = intPreferencesKey("telegram_api_id")
        val TELEGRAM_API_HASH = stringPreferencesKey("telegram_api_hash")
        val TELEGRAM_PHONE_NUMBER = stringPreferencesKey("telegram_phone_number")
        val TELEGRAM_ACCOUNT_NAME = stringPreferencesKey("telegram_account_name")
        val TELEGRAM_USER_ID = longPreferencesKey("telegram_user_id")
        val TELEGRAM_USERNAME = stringPreferencesKey("telegram_username")
        val TELEGRAM_CHANNEL_ID = longPreferencesKey("telegram_channel_id")
        val TELEGRAM_CHANNEL_TITLE = stringPreferencesKey("telegram_channel_title")
        val TELEGRAM_ROOT_MESSAGE_ID = longPreferencesKey("telegram_root_message_id")
        val TELEGRAM_INDEX_MESSAGE_ID = longPreferencesKey("telegram_index_message_id")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val CATALOG_ROW_ORDER_CSV = stringPreferencesKey("catalog_row_order_csv")
        val PREFERRED_VIDEO_QUALITY_ID = stringPreferencesKey("preferred_video_quality_id")
        val AUTH_SESSION_LOCKED = booleanPreferencesKey("auth_session_locked")
        val AUTH_USER_UID = stringPreferencesKey("auth_user_uid")
        val AUTH_USER_NAME = stringPreferencesKey("auth_user_name")
        val AUTH_USER_EMAIL = stringPreferencesKey("auth_user_email")
        val AUTH_USER_PHOTO = stringPreferencesKey("auth_user_photo")
        val PURGED_STARTER_PROFILES_V1 = booleanPreferencesKey("purged_starter_profiles_v1")
        val SYNCED_VIRTUAL_EPISODE_TITLES_V401 = booleanPreferencesKey("synced_virtual_episode_titles_v401")
    }

    val settingsFlow: Flow<AppSettings> = context.telegramTvPrefsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                runCatching { AppThemeMode.valueOf(name) }.getOrNull()
            } ?: AppThemeMode.AMOLED,
            isGridView = prefs[Keys.IS_GRID_VIEW] ?: true,
            sortOrder = prefs[Keys.SORT_ORDER]?.let { name ->
                runCatching { MediaSortOrder.valueOf(name) }.getOrNull()
            } ?: MediaSortOrder.MODIFIED_DESC,
            http1TurboMode = prefs[Keys.HTTP1_TURBO_MODE] ?: true,
            maxConcurrentUploads = (prefs[Keys.MAX_CONCURRENT_UPLOADS] ?: 1).coerceIn(1, 3),
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT_DOWNLOADS] ?: 2).coerceIn(1, 3),
            subtitleFontSizeScale = (prefs[Keys.SUBTITLE_FONT_SIZE_SCALE] ?: 1.0f).coerceIn(0.75f, 1.75f),
            audioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS,
            keepWakeLock = prefs[Keys.KEEP_WAKE_LOCK] ?: true,
            keepWifiHighPerf = prefs[Keys.KEEP_WIFI_HIGH_PERF] ?: true,
            telegramApiId = prefs[Keys.TELEGRAM_API_ID] ?: 0,
            telegramApiHash = prefs[Keys.TELEGRAM_API_HASH].orEmpty(),
            telegramPhoneNumber = prefs[Keys.TELEGRAM_PHONE_NUMBER].orEmpty(),
            telegramAccountName = prefs[Keys.TELEGRAM_ACCOUNT_NAME].orEmpty(),
            telegramUserId = prefs[Keys.TELEGRAM_USER_ID] ?: 0L,
            telegramUsername = prefs[Keys.TELEGRAM_USERNAME].orEmpty(),
            telegramChannelId = prefs[Keys.TELEGRAM_CHANNEL_ID] ?: 0L,
            telegramChannelTitle = prefs[Keys.TELEGRAM_CHANNEL_TITLE].orEmpty(),
            telegramRootMessageId = prefs[Keys.TELEGRAM_ROOT_MESSAGE_ID] ?: 0L,
            telegramIndexMessageId = prefs[Keys.TELEGRAM_INDEX_MESSAGE_ID] ?: 0L,
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID].orEmpty().ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID },
            catalogRowOrderCsv = prefs[Keys.CATALOG_ROW_ORDER_CSV].orEmpty(),
            preferredVideoQualityId = prefs[Keys.PREFERRED_VIDEO_QUALITY_ID].orEmpty().ifBlank { "auto" },
            authSessionLocked = prefs[Keys.AUTH_SESSION_LOCKED] ?: false,
            authUserUid = prefs[Keys.AUTH_USER_UID].orEmpty(),
            authUserName = prefs[Keys.AUTH_USER_NAME].orEmpty(),
            authUserEmail = prefs[Keys.AUTH_USER_EMAIL].orEmpty(),
            authUserPhoto = prefs[Keys.AUTH_USER_PHOTO].orEmpty(),
            purgedStarterProfilesV1 = prefs[Keys.PURGED_STARTER_PROFILES_V1] ?: false,
            syncedVirtualEpisodeTitlesV401 = prefs[Keys.SYNCED_VIRTUAL_EPISODE_TITLES_V401] ?: false
        )
    }

    @Volatile
    var onSettingsChanged: (() -> Unit)? = null

    private fun notifyChanged() {
        onSettingsChanged?.invoke()
    }

    suspend fun current(): AppSettings = settingsFlow.first()

    suspend fun restoreFromBackup(restored: AppSettings) {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.THEME_MODE] = restored.themeMode.name
            it[Keys.IS_GRID_VIEW] = restored.isGridView
            it[Keys.SORT_ORDER] = restored.sortOrder.name
            it[Keys.HTTP1_TURBO_MODE] = restored.http1TurboMode
            it[Keys.MAX_CONCURRENT_UPLOADS] = restored.maxConcurrentUploads.coerceIn(1, 3)
            it[Keys.MAX_CONCURRENT_DOWNLOADS] = restored.maxConcurrentDownloads.coerceIn(1, 3)
            it[Keys.SUBTITLE_FONT_SIZE_SCALE] = restored.subtitleFontSizeScale.coerceIn(0.75f, 1.75f)
            it[Keys.AUDIO_ENHANCEMENT_MODE] = restored.audioEnhancementMode.name
            it[Keys.KEEP_WAKE_LOCK] = restored.keepWakeLock
            it[Keys.KEEP_WIFI_HIGH_PERF] = restored.keepWifiHighPerf
            it[Keys.TELEGRAM_API_ID] = restored.telegramApiId
            it[Keys.TELEGRAM_API_HASH] = restored.telegramApiHash.trim()
            it[Keys.TELEGRAM_PHONE_NUMBER] = restored.telegramPhoneNumber.trim()
            it[Keys.TELEGRAM_ACCOUNT_NAME] = restored.telegramAccountName.trim()
            it[Keys.TELEGRAM_USER_ID] = restored.telegramUserId
            it[Keys.TELEGRAM_USERNAME] = restored.telegramUsername.trim()
            it[Keys.TELEGRAM_CHANNEL_ID] = restored.telegramChannelId
            it[Keys.TELEGRAM_CHANNEL_TITLE] = restored.telegramChannelTitle.trim()
            it[Keys.TELEGRAM_ROOT_MESSAGE_ID] = restored.telegramRootMessageId
            it[Keys.TELEGRAM_INDEX_MESSAGE_ID] = restored.telegramIndexMessageId
            it[Keys.ACTIVE_PROFILE_ID] = restored.activeProfileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
            it[Keys.CATALOG_ROW_ORDER_CSV] = restored.catalogRowOrderCsv
            it[Keys.PREFERRED_VIDEO_QUALITY_ID] = restored.preferredVideoQualityId.ifBlank { "auto" }
        }
    }

    suspend fun setActiveProfileId(profileId: String) {
        val clean = profileId.trim().ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID }
        context.telegramTvPrefsDataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = clean }
        notifyChanged()
    }

    suspend fun setAuthSessionLock(
        uid: String,
        displayName: String,
        email: String,
        photoUrl: String?
    ) {
        if (uid.isBlank()) return
        context.telegramTvPrefsDataStore.edit {
            it[Keys.AUTH_SESSION_LOCKED] = true
            it[Keys.AUTH_USER_UID] = uid
            it[Keys.AUTH_USER_NAME] = displayName
            it[Keys.AUTH_USER_EMAIL] = email
            it[Keys.AUTH_USER_PHOTO] = photoUrl.orEmpty()
        }
    }

    suspend fun clearAuthSessionLock() {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.AUTH_SESSION_LOCKED] = false
            it[Keys.AUTH_USER_UID] = ""
            it[Keys.AUTH_USER_NAME] = ""
            it[Keys.AUTH_USER_EMAIL] = ""
            it[Keys.AUTH_USER_PHOTO] = ""
        }
    }

    suspend fun markPurgedStarterProfilesV1() {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.PURGED_STARTER_PROFILES_V1] = true
        }
    }

    suspend fun markSyncedVirtualEpisodeTitlesV401() {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.SYNCED_VIRTUAL_EPISODE_TITLES_V401] = true
        }
    }

    suspend fun setCatalogRowOrder(order: List<String>) {
        val serialized = order.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("|")
        context.telegramTvPrefsDataStore.edit { it[Keys.CATALOG_ROW_ORDER_CSV] = serialized }
        notifyChanged()
    }

    suspend fun setPreferredVideoQualityId(qualityId: String) {
        val clean = qualityId.trim().ifBlank { "auto" }
        context.telegramTvPrefsDataStore.edit { it[Keys.PREFERRED_VIDEO_QUALITY_ID] = clean }
        notifyChanged()
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.telegramTvPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
        notifyChanged()
    }

    suspend fun setGridView(isGrid: Boolean) {
        context.telegramTvPrefsDataStore.edit { it[Keys.IS_GRID_VIEW] = isGrid }
        notifyChanged()
    }

    suspend fun setSortOrder(order: MediaSortOrder) {
        context.telegramTvPrefsDataStore.edit { it[Keys.SORT_ORDER] = order.name }
        notifyChanged()
    }

    suspend fun setHttp1TurboMode(enabled: Boolean) {
        context.telegramTvPrefsDataStore.edit { it[Keys.HTTP1_TURBO_MODE] = enabled }
        notifyChanged()
    }

    suspend fun setMaxConcurrentUploads(count: Int) {
        context.telegramTvPrefsDataStore.edit { it[Keys.MAX_CONCURRENT_UPLOADS] = count.coerceIn(1, 3) }
        notifyChanged()
    }

    suspend fun setMaxConcurrentDownloads(count: Int) {
        context.telegramTvPrefsDataStore.edit { it[Keys.MAX_CONCURRENT_DOWNLOADS] = count.coerceIn(1, 3) }
        notifyChanged()
    }

    suspend fun setSubtitleFontSizeScale(scale: Float) {
        context.telegramTvPrefsDataStore.edit { it[Keys.SUBTITLE_FONT_SIZE_SCALE] = scale.coerceIn(0.75f, 1.75f) }
        notifyChanged()
    }

    suspend fun setAudioEnhancementMode(mode: AudioEnhancementMode) {
        context.telegramTvPrefsDataStore.edit { it[Keys.AUDIO_ENHANCEMENT_MODE] = mode.name }
        notifyChanged()
    }

    suspend fun setKeepWakeLock(enabled: Boolean) {
        context.telegramTvPrefsDataStore.edit { it[Keys.KEEP_WAKE_LOCK] = enabled }
        notifyChanged()
    }

    suspend fun setKeepWifiHighPerf(enabled: Boolean) {
        context.telegramTvPrefsDataStore.edit { it[Keys.KEEP_WIFI_HIGH_PERF] = enabled }
        notifyChanged()
    }

    suspend fun setTelegramCredentials(apiId: Int, apiHash: String, phoneNumber: String) {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.TELEGRAM_API_ID] = apiId
            it[Keys.TELEGRAM_API_HASH] = apiHash.trim()
            it[Keys.TELEGRAM_PHONE_NUMBER] = phoneNumber.trim()
        }
        notifyChanged()
    }

    suspend fun setTelegramAccountInfo(
        accountName: String,
        userId: Long,
        username: String,
        phoneNumber: String
    ) {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.TELEGRAM_ACCOUNT_NAME] = accountName.trim()
            it[Keys.TELEGRAM_USER_ID] = userId
            it[Keys.TELEGRAM_USERNAME] = username.trim()
            if (phoneNumber.isNotBlank()) {
                it[Keys.TELEGRAM_PHONE_NUMBER] = phoneNumber.trim()
            }
        }
        notifyChanged()
    }

    suspend fun setTelegramChannelInfo(
        channelId: Long,
        rootMessageId: Long? = null,
        indexMessageId: Long? = null,
        channelTitle: String? = null
    ) {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.TELEGRAM_CHANNEL_ID] = channelId
            if (rootMessageId != null) {
                it[Keys.TELEGRAM_ROOT_MESSAGE_ID] = rootMessageId
            }
            if (indexMessageId != null) {
                it[Keys.TELEGRAM_INDEX_MESSAGE_ID] = indexMessageId
            }
            if (!channelTitle.isNullOrBlank()) {
                it[Keys.TELEGRAM_CHANNEL_TITLE] = channelTitle.trim()
            }
        }
        notifyChanged()
    }

    suspend fun clearTelegramAccountInfo(clearCredentials: Boolean = false) {
        context.telegramTvPrefsDataStore.edit {
            it[Keys.TELEGRAM_ACCOUNT_NAME] = ""
            it[Keys.TELEGRAM_USER_ID] = 0L
            it[Keys.TELEGRAM_USERNAME] = ""
            it[Keys.TELEGRAM_CHANNEL_ID] = 0L
            it[Keys.TELEGRAM_CHANNEL_TITLE] = ""
            it[Keys.TELEGRAM_ROOT_MESSAGE_ID] = 0L
            it[Keys.TELEGRAM_INDEX_MESSAGE_ID] = 0L
            if (clearCredentials) {
                it[Keys.TELEGRAM_API_ID] = 0
                it[Keys.TELEGRAM_API_HASH] = ""
                it[Keys.TELEGRAM_PHONE_NUMBER] = ""
            }
        }
        notifyChanged()
    }
}
