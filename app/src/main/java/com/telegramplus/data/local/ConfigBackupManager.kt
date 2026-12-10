package com.telegramplus.data.local

import android.content.Context
import com.telegramplus.engine.TechLogStore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

@JsonClass(generateAdapter = true)
data class SettingsBackupDto(
    val themeMode: String = AppThemeMode.AMOLED.name,
    val isGridView: Boolean = true,
    val sortOrder: String = MediaSortOrder.MODIFIED_DESC.name,
    val http1TurboMode: Boolean = true,
    val maxConcurrentUploads: Int = 1,
    val maxConcurrentDownloads: Int = 2,
    val subtitleFontSizeScale: Float = 1.0f,
    val audioEnhancementMode: String = AudioEnhancementMode.MEDIUM.name,
    val keepWakeLock: Boolean = true,
    val keepWifiHighPerf: Boolean = true,
    val telegramApiId: Int = 0,
    val telegramApiHash: String = "",
    val telegramPhoneNumber: String = "",
    val telegramAccountName: String = "",
    val telegramUserId: Long = 0L,
    val telegramUsername: String = "",
    val telegramChannelId: Long = 0L,
    val telegramRootMessageId: Long = 0L,
    val telegramIndexMessageId: Long = 0L,
    val activeProfileId: String = ProfileConstraints.DEFAULT_PROFILE_ID,
    val catalogRowOrderCsv: String = "",
    val preferredVideoQualityId: String = "auto"
)

@JsonClass(generateAdapter = true)
data class ConfigBackupPayload(
    val version: Int = 2,
    val exportedAt: Long = System.currentTimeMillis(),
    val settings: SettingsBackupDto = SettingsBackupDto()
)

object ConfigBackupSerializer {
    private val moshi: Moshi by lazy { Moshi.Builder().build() }
    private val adapter by lazy { moshi.adapter(ConfigBackupPayload::class.java).indent("  ") }

    fun toJson(settings: AppSettings): String {
        val payload = ConfigBackupPayload(
            version = 2,
            exportedAt = System.currentTimeMillis(),
            settings = SettingsBackupDto(
                themeMode = settings.themeMode.name,
                isGridView = settings.isGridView,
                sortOrder = settings.sortOrder.name,
                http1TurboMode = settings.http1TurboMode,
                maxConcurrentUploads = settings.maxConcurrentUploads,
                maxConcurrentDownloads = settings.maxConcurrentDownloads,
                subtitleFontSizeScale = settings.subtitleFontSizeScale,
                audioEnhancementMode = settings.audioEnhancementMode.name,
                keepWakeLock = settings.keepWakeLock,
                keepWifiHighPerf = settings.keepWifiHighPerf,
                telegramApiId = settings.telegramApiId,
                telegramApiHash = settings.telegramApiHash,
                telegramPhoneNumber = settings.telegramPhoneNumber,
                telegramAccountName = settings.telegramAccountName,
                telegramUserId = settings.telegramUserId,
                telegramUsername = settings.telegramUsername,
                telegramChannelId = settings.telegramChannelId,
                telegramRootMessageId = settings.telegramRootMessageId,
                telegramIndexMessageId = settings.telegramIndexMessageId,
                activeProfileId = settings.activeProfileId,
                catalogRowOrderCsv = settings.catalogRowOrderCsv,
                preferredVideoQualityId = settings.preferredVideoQualityId
            )
        )
        return adapter.toJson(payload)
    }

    fun fromJson(rawJson: String): ConfigBackupPayload? {
        if (rawJson.isBlank()) return null
        return runCatching { adapter.fromJson(rawJson) }.getOrNull()
    }

    fun toAppSettings(dto: SettingsBackupDto): AppSettings {
        return AppSettings(
            themeMode = runCatching { AppThemeMode.valueOf(dto.themeMode) }.getOrDefault(AppThemeMode.AMOLED),
            isGridView = dto.isGridView,
            sortOrder = runCatching { MediaSortOrder.valueOf(dto.sortOrder) }.getOrDefault(MediaSortOrder.MODIFIED_DESC),
            http1TurboMode = dto.http1TurboMode,
            maxConcurrentUploads = dto.maxConcurrentUploads.coerceIn(1, 3),
            maxConcurrentDownloads = dto.maxConcurrentDownloads.coerceIn(1, 3),
            subtitleFontSizeScale = dto.subtitleFontSizeScale.coerceIn(0.75f, 1.75f),
            audioEnhancementMode = runCatching { AudioEnhancementMode.valueOf(dto.audioEnhancementMode) }
                .getOrDefault(AudioEnhancementMode.MEDIUM),
            keepWakeLock = dto.keepWakeLock,
            keepWifiHighPerf = dto.keepWifiHighPerf,
            telegramApiId = dto.telegramApiId,
            telegramApiHash = dto.telegramApiHash.trim(),
            telegramPhoneNumber = dto.telegramPhoneNumber.trim(),
            telegramAccountName = dto.telegramAccountName.trim(),
            telegramUserId = dto.telegramUserId,
            telegramUsername = dto.telegramUsername.trim(),
            telegramChannelId = dto.telegramChannelId,
            telegramRootMessageId = dto.telegramRootMessageId,
            telegramIndexMessageId = dto.telegramIndexMessageId,
            activeProfileId = dto.activeProfileId.ifBlank { ProfileConstraints.DEFAULT_PROFILE_ID },
            catalogRowOrderCsv = dto.catalogRowOrderCsv,
            preferredVideoQualityId = dto.preferredVideoQualityId.ifBlank { "auto" }
        )
    }
}

class ConfigBackupManager(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val logStore: TechLogStore
) {
    companion object {
        const val BACKUP_FILE_NAME = "telegramtv_config_backup.json"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private var debounceJob: Job? = null

    val backupFile: File
        get() = File(context.filesDir, BACKUP_FILE_NAME)

    fun scheduleAutoBackup() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(250L)
            runCatching { writeBackupNow() }
        }
    }

    suspend fun writeBackupNow() = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val settings = settingsStore.current()
            val json = ConfigBackupSerializer.toJson(settings)
            val tmpFile = File(context.filesDir, "$BACKUP_FILE_NAME.tmp")
            tmpFile.writeText(json, Charsets.UTF_8)
            if (!tmpFile.renameTo(backupFile)) {
                backupFile.writeText(json, Charsets.UTF_8)
                runCatching { tmpFile.delete() }
            }
        }
    }

    suspend fun restoreIfEmptyOnStartup(): Boolean = withContext(Dispatchers.IO) {
        val file = backupFile
        if (!file.exists() || file.length() <= 0L) return@withContext false

        val payload = runCatching {
            ConfigBackupSerializer.fromJson(file.readText(Charsets.UTF_8))
        }.getOrNull() ?: return@withContext false

        val currentSettings = settingsStore.current()
        val settingsMissing = currentSettings.telegramApiHash.isBlank() &&
            currentSettings.telegramApiId == 0

        if (!settingsMissing) {
            return@withContext false
        }

        val restored = ConfigBackupSerializer.toAppSettings(payload.settings)
        val merged = currentSettings.copy(
            themeMode = restored.themeMode,
            isGridView = restored.isGridView,
            sortOrder = restored.sortOrder,
            http1TurboMode = restored.http1TurboMode,
            maxConcurrentUploads = restored.maxConcurrentUploads,
            maxConcurrentDownloads = restored.maxConcurrentDownloads,
            subtitleFontSizeScale = restored.subtitleFontSizeScale,
            audioEnhancementMode = restored.audioEnhancementMode,
            keepWakeLock = restored.keepWakeLock,
            keepWifiHighPerf = restored.keepWifiHighPerf,
            telegramApiId = if (currentSettings.telegramApiId != 0) currentSettings.telegramApiId else restored.telegramApiId,
            telegramApiHash = currentSettings.telegramApiHash.ifBlank { restored.telegramApiHash },
            telegramPhoneNumber = currentSettings.telegramPhoneNumber.ifBlank { restored.telegramPhoneNumber },
            telegramAccountName = currentSettings.telegramAccountName.ifBlank { restored.telegramAccountName },
            telegramUserId = if (currentSettings.telegramUserId != 0L) currentSettings.telegramUserId else restored.telegramUserId,
            telegramUsername = currentSettings.telegramUsername.ifBlank { restored.telegramUsername },
            telegramChannelId = if (currentSettings.telegramChannelId != 0L) currentSettings.telegramChannelId else restored.telegramChannelId,
            telegramRootMessageId = if (currentSettings.telegramRootMessageId != 0L) currentSettings.telegramRootMessageId else restored.telegramRootMessageId,
            telegramIndexMessageId = if (currentSettings.telegramIndexMessageId != 0L) currentSettings.telegramIndexMessageId else restored.telegramIndexMessageId,
            activeProfileId = currentSettings.activeProfileId.ifBlank { restored.activeProfileId },
            catalogRowOrderCsv = currentSettings.catalogRowOrderCsv.ifBlank { restored.catalogRowOrderCsv },
            preferredVideoQualityId = currentSettings.preferredVideoQualityId.ifBlank { restored.preferredVideoQualityId }
        )
        settingsStore.restoreFromBackup(merged)
        logStore.add("CONFIG", "Kayıtlı Telegram yapılandırması otomatik yedekten geri yüklendi.")
        true
    }

    suspend fun exportToJson(): String = withContext(Dispatchers.IO) {
        val settings = settingsStore.current()
        ConfigBackupSerializer.toJson(settings)
    }

    suspend fun importFromJson(rawJson: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = ConfigBackupSerializer.fromJson(rawJson)
                ?: throw IllegalArgumentException("Geçersiz JSON yedek dosyası.")
            val restoredSettings = ConfigBackupSerializer.toAppSettings(payload.settings)
            settingsStore.restoreFromBackup(restoredSettings)
            writeBackupNow()
            logStore.add("CONFIG", "Telegram yapılandırması ve tercihler JSON dosyasından içe aktarıldı.")
            true
        }
    }
}
