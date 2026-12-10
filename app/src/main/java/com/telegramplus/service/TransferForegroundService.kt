package com.telegramplus.service

import android.app.Service
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.telegramplus.TelegramTvApplication
import com.telegramplus.data.local.TransferDirection
import com.telegramplus.data.local.TransferStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class TransferForegroundService : Service() {

    companion object {
        const val ACTION_START_QUEUE = "com.telegramplus.action.START_QUEUE"
        const val ACTION_PAUSE_TASK = "com.telegramplus.action.PAUSE_TASK"
        const val ACTION_RESUME_TASK = "com.telegramplus.action.RESUME_TASK"
        const val ACTION_CANCEL_TASK = "com.telegramplus.action.CANCEL_TASK"
        const val ACTION_PAUSE_ALL = "com.telegramplus.action.PAUSE_ALL"
        const val ACTION_CANCEL_ALL = "com.telegramplus.action.CANCEL_ALL"
        const val EXTRA_TASK_ID = "extra_task_id"

        fun startQueue(context: Context, grantedUris: List<Uri> = emptyList()) {
            val intent = Intent(context, TransferForegroundService::class.java).apply {
                action = ACTION_START_QUEUE
                if (grantedUris.isNotEmpty()) {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val clip = ClipData.newUri(context.contentResolver, "TelegramTvUploads", grantedUris.first())
                    grantedUris.drop(1).forEach { uri ->
                        clip.addItem(ClipData.Item(uri))
                    }
                    clipData = clip
                }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pauseTask(context: Context, taskId: String) {
            val intent = Intent(context, TransferForegroundService::class.java).apply {
                action = ACTION_PAUSE_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            runCatching { context.startService(intent) }
        }

        fun resumeTask(context: Context, taskId: String) {
            val intent = Intent(context, TransferForegroundService::class.java).apply {
                action = ACTION_RESUME_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelTask(context: Context, taskId: String) {
            val intent = Intent(context, TransferForegroundService::class.java).apply {
                action = ACTION_CANCEL_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            runCatching { context.startService(intent) }
        }
    }

    private val app by lazy { application as TelegramTvApplication }
    private val container by lazy { app.container }
    private val notificationManager by lazy { TransferNotificationManager(this) }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val uploadDispatcher = Dispatchers.IO.limitedParallelism(3)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val downloadDispatcher = Dispatchers.IO.limitedParallelism(3)

    private val runningUploadJobs = ConcurrentHashMap<String, Job>()
    private val runningDownloadJobs = ConcurrentHashMap<String, Job>()

    private var uploadCoordinatorJob: Job? = null
    private var downloadCoordinatorJob: Job? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val lastNotifyMs = AtomicLong(0L)
    private val sessionCompletedUploads = AtomicInteger(0)
    private val sessionCompletedDownloads = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundSafe()
        serviceScope.launch {
            container.networkMonitor.connectivityRestored.collect {
                val activeCount = container.database.transferTaskDao().countActiveTasks()
                if (activeCount > 0) {
                    container.logStore.add("SERVICE", "İnternet geri geldi; $activeCount aktif aktarım devam ettiriliyor.")
                    acquireLocksIfConfigured()
                    ensureCoordinatorsRunning()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()

        when (intent?.action) {
            ACTION_PAUSE_TASK -> {
                val id = intent.getStringExtra(EXTRA_TASK_ID)
                if (!id.isNullOrBlank()) {
                    serviceScope.launch {
                        container.transferRepository.markPaused(id)
                        container.telegramUploadEngine.abortTask(id)
                        container.telegramDownloadEngine.abortTask(id)
                        runningUploadJobs.remove(id)?.cancel()
                        runningDownloadJobs.remove(id)?.cancel()
                        maybeStopWhenIdle()
                    }
                }
            }
            ACTION_RESUME_TASK -> {
                val id = intent.getStringExtra(EXTRA_TASK_ID)
                if (!id.isNullOrBlank()) {
                    serviceScope.launch {
                        container.transferRepository.markResumed(id)
                        ensureCoordinatorsRunning()
                    }
                }
            }
            ACTION_CANCEL_TASK -> {
                val id = intent.getStringExtra(EXTRA_TASK_ID)
                if (!id.isNullOrBlank()) {
                    serviceScope.launch {
                        container.transferRepository.markCancelled(id)
                        container.telegramUploadEngine.abortTask(id)
                        container.telegramDownloadEngine.abortTask(id)
                        runningUploadJobs.remove(id)?.cancel()
                        runningDownloadJobs.remove(id)?.cancel()
                        maybeStopWhenIdle()
                    }
                }
            }
            ACTION_PAUSE_ALL -> {
                serviceScope.launch {
                    val dao = container.database.transferTaskDao()
                    val uploads = dao.getRunnableTasksByDirection(TransferDirection.UPLOAD.name)
                    val downloads = dao.getRunnableTasksByDirection(TransferDirection.DOWNLOAD.name)
                    (uploads + downloads).forEach {
                        container.transferRepository.markPaused(it.id)
                    }
                    container.telegramUploadEngine.abortAll()
                    container.telegramDownloadEngine.abortAll()
                    runningUploadJobs.values.forEach { it.cancel() }
                    runningDownloadJobs.values.forEach { it.cancel() }
                    runningUploadJobs.clear()
                    runningDownloadJobs.clear()
                    maybeStopWhenIdle()
                }
            }
            ACTION_CANCEL_ALL -> {
                serviceScope.launch {
                    val dao = container.database.transferTaskDao()
                    val uploads = dao.getRunnableTasksByDirection(TransferDirection.UPLOAD.name)
                    val downloads = dao.getRunnableTasksByDirection(TransferDirection.DOWNLOAD.name)
                    (uploads + downloads).forEach {
                        container.transferRepository.markCancelled(it.id)
                    }
                    container.telegramUploadEngine.abortAll()
                    container.telegramDownloadEngine.abortAll()
                    runningUploadJobs.values.forEach { it.cancel() }
                    runningDownloadJobs.values.forEach { it.cancel() }
                    runningUploadJobs.clear()
                    runningDownloadJobs.clear()
                    maybeStopWhenIdle()
                }
            }
            else -> {
                serviceScope.launch {
                    acquireLocksIfConfigured()
                    ensureCoordinatorsRunning()
                }
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int) {
        container.logStore.add("SERVICE", "Android FGS süre sınırına ulaşıldı; WorkManager ile kurtarma planlanıyor.")
        TransferRecoveryWorker.scheduleImmediate(applicationContext)
        stopSelf(startId)
    }

    override fun onDestroy() {
        container.telegramUploadEngine.abortAll()
        container.telegramDownloadEngine.abortAll()
        releaseLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe() {
        val notification = notificationManager.buildForegroundNotification(
            telemetry = container.telemetryStore.state.value,
            primaryFileName = null,
            pendingCount = 0
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                TransferNotificationManager.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(TransferNotificationManager.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun ensureCoordinatorsRunning() {
        if (uploadCoordinatorJob?.isActive != true) {
            uploadCoordinatorJob = serviceScope.launch(uploadDispatcher) {
                runDirectionLoop(TransferDirection.UPLOAD)
            }
        }
        if (downloadCoordinatorJob?.isActive != true) {
            downloadCoordinatorJob = serviceScope.launch(downloadDispatcher) {
                runDirectionLoop(TransferDirection.DOWNLOAD)
            }
        }
    }

    private suspend fun runDirectionLoop(direction: TransferDirection) {
        val runningMap = if (direction == TransferDirection.UPLOAD) runningUploadJobs else runningDownloadJobs
        val dispatcher = if (direction == TransferDirection.UPLOAD) uploadDispatcher else downloadDispatcher
        val dao = container.database.transferTaskDao()

        while (true) {
            val settings = container.settingsStore.current()
            val maxParallel = if (direction == TransferDirection.UPLOAD) {
                settings.maxConcurrentUploads.coerceIn(1, 3)
            } else {
                settings.maxConcurrentDownloads.coerceIn(1, 3)
            }

            runningMap.entries.removeIf { !it.value.isActive }

            val candidates = dao.getRunnableTasksByDirection(direction.name)
                .filter { !runningMap.containsKey(it.id) }

            if (candidates.isEmpty() && runningMap.isEmpty()) {
                maybeStopWhenIdle()
                return
            }

            val availableSlots = (maxParallel - runningMap.size).coerceAtLeast(0)
            if (availableSlots > 0 && candidates.isNotEmpty()) {
                acquireLocksIfConfigured()
                val toStart = candidates.take(availableSlots)
                val semaphore = Semaphore(maxParallel)
                toStart.forEach { task ->
                    val job = serviceScope.launch(dispatcher) {
                        semaphore.withPermit {
                            if (direction == TransferDirection.UPLOAD) {
                                container.telegramUploadEngine.executeUpload(task.id) {
                                    refreshNotificationThrottled(task.fileName)
                                }
                                val updated = dao.getById(task.id)
                                if (updated?.statusEnum == TransferStatus.COMPLETED) {
                                    sessionCompletedUploads.incrementAndGet()
                                }
                            } else {
                                container.telegramDownloadEngine.executeDownload(task.id) {
                                    refreshNotificationThrottled(task.fileName)
                                }
                                val updated = dao.getById(task.id)
                                if (updated?.statusEnum == TransferStatus.COMPLETED) {
                                    sessionCompletedDownloads.incrementAndGet()
                                }
                            }
                        }
                    }
                    runningMap[task.id] = job
                }
            }

            delay(350L)
        }
    }

    private fun refreshNotificationThrottled(primaryFileName: String?) {
        val now = SystemClock.elapsedRealtime()
        val prev = lastNotifyMs.get()
        if (now - prev < 500L) return
        if (!lastNotifyMs.compareAndSet(prev, now)) return

        serviceScope.launch {
            val pendingCount = container.database.transferTaskDao().countActiveTasks()
            notificationManager.updateForegroundNotification(
                telemetry = container.telemetryStore.state.value,
                primaryFileName = primaryFileName,
                pendingCount = pendingCount
            )
        }
    }

    private suspend fun maybeStopWhenIdle() {
        val activeUploads = runningUploadJobs.values.count { it.isActive }
        val activeDownloads = runningDownloadJobs.values.count { it.isActive }
        val pendingCount = container.database.transferTaskDao().countActiveTasks()
        if (activeUploads == 0 && activeDownloads == 0 && pendingCount == 0) {
            val upDone = sessionCompletedUploads.getAndSet(0)
            val downDone = sessionCompletedDownloads.getAndSet(0)
            if (upDone > 0 || downDone > 0) {
                notificationManager.showCompletedSummary(upDone, downDone)
            }
            releaseLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun acquireLocksIfConfigured() {
        val settings = container.settingsStore.current()
        if (settings.keepWakeLock && wakeLock?.isHeld != true) {
            runCatching {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TelegramTV::TransferWakeLock").apply {
                    setReferenceCounted(false)
                    acquire(6 * 60 * 60 * 1000L)
                }
            }
        }
        if (settings.keepWifiHighPerf && wifiLock?.isHeld != true) {
            runCatching {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "TelegramTV::WifiLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        container.telemetryStore.updateLocks(
            wakeLockHeld = wakeLock?.isHeld == true,
            wifiLockHeld = wifiLock?.isHeld == true
        )
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wakeLock = null
        wifiLock = null
        container.telemetryStore.updateLocks(wakeLockHeld = false, wifiLockHeld = false)
    }
}
