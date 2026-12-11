package com.telegramplus

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.google.firebase.FirebaseApp
import com.telegramplus.data.local.ConfigBackupManager
import com.telegramplus.data.local.DriveDatabase
import com.telegramplus.data.local.OfflineVaultManager
import com.telegramplus.data.local.SettingsStore
import com.telegramplus.data.repository.CourseRepository
import com.telegramplus.data.repository.LessonCompletionBanner
import com.telegramplus.data.repository.MovieRepository
import com.telegramplus.data.repository.OnlineSubtitleRepository
import com.telegramplus.data.repository.TransferRepository
import com.telegramplus.engine.NetworkMonitor
import com.telegramplus.engine.TechLogStore
import com.telegramplus.engine.TransferTelemetryStore
import com.telegramplus.proxy.LocalStreamProxyServer
import com.telegramplus.service.TransferForegroundService
import com.telegramplus.telegram.TdLibManager
import com.telegramplus.telegram.TelegramDownloadEngine
import com.telegramplus.telegram.TelegramUploadEngine
import com.telegramplus.telegram.TelegramVfsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val database = DriveDatabase.getInstance(application)
    val settingsStore = SettingsStore(application)
    val logStore = TechLogStore()
    val networkMonitor = NetworkMonitor(application)
    val telemetryStore = TransferTelemetryStore()
    val offlineVaultManager = OfflineVaultManager(application, database.offlineVaultDao())

    val configBackupManager = ConfigBackupManager(
        context = application,
        settingsStore = settingsStore,
        logStore = logStore
    )

    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        initScope.launch {
            runCatching { configBackupManager.restoreIfEmptyOnStartup() }
            runCatching {
                val curSettings = settingsStore.current()
                if (!curSettings.purgedStarterProfilesV1) {
                    database.profileDao().purgeStarterAndDefaultProfiles()
                    settingsStore.markPurgedStarterProfilesV1()
                }
                val forceSyncAll = !curSettings.syncedVirtualEpisodeTitlesV401
                val migrated = movieRepository.normalizeVirtualEpisodeTitlesToMovieTitles(forceSyncAll = forceSyncAll)
                if (forceSyncAll) {
                    settingsStore.markSyncedVirtualEpisodeTitlesV401()
                }
                if (migrated) {
                    firebaseCloudSyncManager.scheduleAutoBackup()
                }
            }
        }
        settingsStore.onSettingsChanged = {
            configBackupManager.scheduleAutoBackup()
            firebaseCloudSyncManager.scheduleAutoBackup()
        }
    }

    val tdLibManager: TdLibManager = TdLibManager.apply {
        initialize(
            context = application,
            settingsStore = settingsStore,
            logStore = logStore
        )
    }

    val telegramVfsRepository = TelegramVfsRepository(
        context = application,
        vfsDao = database.telegramVfsDao(),
        settingsStore = settingsStore,
        logStore = logStore
    )

    init {
        tdLibManager.registerSessionReadySyncCallback {
            telegramVfsRepository.syncIndexFromCloud()
        }
    }

    val transferRepository = TransferRepository(
        context = application,
        taskDao = database.transferTaskDao(),
        logStore = logStore
    )

    val courseRepository = CourseRepository(
        courseDao = database.courseDao(),
        context = application
    )

    val movieRepository = MovieRepository(
        movieDao = database.movieDao(),
        context = application,
        settingsStore = settingsStore
    )

    val firebaseCloudSyncManager = com.telegramplus.cloud.FirebaseCloudSyncManager(
        context = application,
        database = database,
        settingsStore = settingsStore,
        logStore = logStore
    )

    val watchPartyManager = com.telegramplus.cloud.WatchPartyManager(context = application)

    val onlineSubtitleRepository = OnlineSubtitleRepository()

    val courseCompletionEvents = MutableSharedFlow<LessonCompletionBanner>(extraBufferCapacity = 8)
    val autoDeleteToastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val telegramUploadEngine = TelegramUploadEngine(
        context = application,
        taskDao = database.transferTaskDao(),
        vfsDao = database.telegramVfsDao(),
        vfsRepository = telegramVfsRepository,
        networkMonitor = networkMonitor,
        telemetryStore = telemetryStore,
        logStore = logStore
    )

    val telegramDownloadEngine = TelegramDownloadEngine(
        context = application,
        taskDao = database.transferTaskDao(),
        vfsRepository = telegramVfsRepository,
        offlineVaultManager = offlineVaultManager,
        networkMonitor = networkMonitor,
        telemetryStore = telemetryStore,
        logStore = logStore
    )

    val streamProxyServer = LocalStreamProxyServer(
        logStore = logStore,
        telegramVfsRepository = telegramVfsRepository
    )

    val userInsightsRepository = com.telegramplus.insights.UserInsightsRepository(
        dao = database.userInsightsDao()
    )

    val castToTvManager = com.telegramplus.cast.CastToTvManager(context = application)

    val directShareRepository = com.telegramplus.directshare.DirectShareRepository(
        context = application,
        logStore = logStore,
        vfsDao = database.telegramVfsDao(),
        vfsRepository = telegramVfsRepository,
        offlineVaultManager = offlineVaultManager
    )

    val uploadManager = com.telegramplus.directshare.DirectShareUploadManager(
        context = application,
        repository = directShareRepository,
        vfsDao = database.telegramVfsDao(),
        logStore = logStore
    )

    init {
        courseRepository.onDataChanged = { firebaseCloudSyncManager.scheduleAutoBackup() }
        movieRepository.onDataChanged = { firebaseCloudSyncManager.scheduleAutoBackup() }
        telegramVfsRepository.onIndexChanged = { firebaseCloudSyncManager.scheduleAutoBackup() }
        userInsightsRepository.onDataChanged = { firebaseCloudSyncManager.scheduleAutoBackup() }
        directShareRepository.onCloudFilesMutated = { firebaseCloudSyncManager.scheduleAutoBackup() }
    }
}

class TelegramTvApplication : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        try {
            FirebaseApp.initializeApp(this)
        } catch (e: Exception) {
            Log.w("TelegramTvApplication", "FirebaseApp.initializeApp skipped: ${e.message}")
        }
        container = AppContainer(this)
        appScope.launch {
            runCatching { container.directShareRepository.syncFromCloudAndCheckExpiry() }
        }
        appScope.launch {
            val taskDao = container.database.transferTaskDao()
            taskDao.resetInterruptedToPending()
            if (taskDao.countActiveTasks() > 0 && container.networkMonitor.isOnline) {
                runCatching { TransferForegroundService.startQueue(this@TelegramTvApplication) }
            }
        }
        appScope.launch {
            container.networkMonitor.connectivityRestored.collect {
                val activeCount = runCatching {
                    container.database.transferTaskDao().countActiveTasks()
                }.getOrDefault(0)
                if (activeCount > 0) {
                    container.logStore.add("NET", "Bağlantı geri geldi, $activeCount bekleyen aktarım otomatik devam ettiriliyor")
                    runCatching { TransferForegroundService.startQueue(this@TelegramTvApplication) }
                }
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .crossfade(true)
            .build()
    }
}
