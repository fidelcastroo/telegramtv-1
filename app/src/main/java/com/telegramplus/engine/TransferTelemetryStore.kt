package com.telegramplus.engine

import androidx.compose.runtime.Immutable
import com.telegramplus.data.local.TransferDirection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Immutable
data class TaskTelemetry(
    val taskId: String,
    val direction: TransferDirection,
    val transferredBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Double,
    val emaSpeedBytesPerSec: Double,
    val speedHistoryMBps: List<Float>,
    val statusDetail: String = ""
)

@Immutable
data class GlobalTransferTelemetry(
    val activeTasks: Map<String, TaskTelemetry> = emptyMap(),
    val totalUploadBytesPerSec: Double = 0.0,
    val totalDownloadBytesPerSec: Double = 0.0,
    val wakeLockHeld: Boolean = false,
    val wifiLockHeld: Boolean = false
) {
    val activeUploadCount: Int
        get() = activeTasks.values.count { it.direction == TransferDirection.UPLOAD }

    val activeDownloadCount: Int
        get() = activeTasks.values.count { it.direction == TransferDirection.DOWNLOAD }
}

class TransferTelemetryStore {

    private val lock = Any()
    private val activeMap = LinkedHashMap<String, TaskTelemetry>()
    private var wakeLock = false
    private var wifiLock = false

    private val _state = MutableStateFlow(GlobalTransferTelemetry())
    val state: StateFlow<GlobalTransferTelemetry> = _state.asStateFlow()

    fun updateTask(telemetry: TaskTelemetry) {
        synchronized(lock) {
            activeMap[telemetry.taskId] = telemetry
            emitLocked()
        }
    }

    fun removeTask(taskId: String) {
        synchronized(lock) {
            if (activeMap.remove(taskId) != null) {
                emitLocked()
            }
        }
    }

    fun updateLocks(wakeLockHeld: Boolean, wifiLockHeld: Boolean) {
        synchronized(lock) {
            wakeLock = wakeLockHeld
            wifiLock = wifiLockHeld
            emitLocked()
        }
    }

    private fun emitLocked() {
        val snapshot = activeMap.toMap()
        val upSpeed = snapshot.values
            .filter { it.direction == TransferDirection.UPLOAD }
            .sumOf { it.emaSpeedBytesPerSec }
        val downSpeed = snapshot.values
            .filter { it.direction == TransferDirection.DOWNLOAD }
            .sumOf { it.emaSpeedBytesPerSec }
        _state.value = GlobalTransferTelemetry(
            activeTasks = snapshot,
            totalUploadBytesPerSec = upSpeed,
            totalDownloadBytesPerSec = downSpeed,
            wakeLockHeld = wakeLock,
            wifiLockHeld = wifiLock
        )
    }
}
