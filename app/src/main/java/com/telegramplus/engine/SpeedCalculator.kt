package com.telegramplus.engine

import android.os.SystemClock

data class SpeedSnapshot(
    val bytesPerSecond: Double,
    val emaBytesPerSecond: Double,
    val historyMBps: List<Float>
)

// Realistic 3-second sliding window speed meter combined with EMA smoothing
// so live MB/s stays responsive while ETA never jumps erratically.
class SpeedCalculator(
    private val windowMillis: Long = 3_000L,
    private val emaAlpha: Double = 0.25,
    private val maxHistoryPoints: Int = 28
) {
    private data class Sample(val timeMs: Long, val bytes: Long)

    private val lock = Any()
    private val window = ArrayDeque<Sample>()
    private var windowBytesSum: Long = 0L
    private var emaSpeed: Double = 0.0
    private var lastHistoryTimeMs: Long = 0L
    private val history = ArrayDeque<Float>()

    fun recordBytes(deltaBytes: Long, nowMs: Long = SystemClock.elapsedRealtime()) {
        if (deltaBytes <= 0L) return
        synchronized(lock) {
            window.addLast(Sample(nowMs, deltaBytes))
            windowBytesSum += deltaBytes
            prune(nowMs)
        }
    }

    fun snapshot(nowMs: Long = SystemClock.elapsedRealtime()): SpeedSnapshot {
        synchronized(lock) {
            prune(nowMs)
            val windowBps = if (window.isEmpty()) {
                0.0
            } else {
                val oldest = window.first().timeMs
                val spanMs = (nowMs - oldest).coerceAtLeast(350L)
                (windowBytesSum.toDouble() * 1000.0) / spanMs.toDouble()
            }

            emaSpeed = when {
                windowBps <= 0.0 -> emaSpeed * 0.5
                emaSpeed <= 0.0 -> windowBps
                else -> (emaAlpha * windowBps) + ((1.0 - emaAlpha) * emaSpeed)
            }
            if (emaSpeed < 64.0) emaSpeed = 0.0

            if (nowMs - lastHistoryTimeMs >= 450L) {
                lastHistoryTimeMs = nowMs
                val mbps = (emaSpeed / (1024.0 * 1024.0)).toFloat().coerceAtLeast(0f)
                history.addLast(mbps)
                while (history.size > maxHistoryPoints) {
                    history.removeFirst()
                }
            }

            return SpeedSnapshot(
                bytesPerSecond = windowBps,
                emaBytesPerSecond = emaSpeed,
                historyMBps = history.toList()
            )
        }
    }

    fun reset() {
        synchronized(lock) {
            window.clear()
            windowBytesSum = 0L
            emaSpeed = 0.0
            lastHistoryTimeMs = 0L
            history.clear()
        }
    }

    private fun prune(nowMs: Long) {
        val cutoff = nowMs - windowMillis
        while (window.isNotEmpty() && window.first().timeMs < cutoff) {
            windowBytesSum -= window.removeFirst().bytes
        }
        if (windowBytesSum < 0L) windowBytesSum = 0L
    }
}
