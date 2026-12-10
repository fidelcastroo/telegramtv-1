package com.telegramplus.media

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.media3.common.C
import androidx.media3.common.Player
import com.telegramplus.data.local.AudioEnhancementMode

/**
 * Hardware/DSP-backed Acoustic & Spatial Soundstage Engine.
 * Supports ONLY two curated studio-tuned profiles:
 * - AudioEnhancementMode.MEDIUM ("Orta"): Clean studio reference curve, balanced vocals, gentle dynamic control.
 * - AudioEnhancementMode.DOLBY_ATMOS ("Dolby Atmos"): Expanded 3D spatial soundstage, deep cinema sub-bass,
 *   dialogue clarity boost, multi-band dynamic range control, and zero-clipping limiter.
 */
class CinematicAudioEngine {
    companion object {
        private const val TAG = "CinematicAudioEngine"
        private val BAND_FREQS_HZ = floatArrayOf(
            31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f
        )
        private val MBC_CUTOFF_HZ = floatArrayOf(120f, 900f, 4200f, 20000f)
    }

    private var boundSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var currentMode: AudioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS

    private var dynamicsProcessing: Any? = null // android.media.audiofx.DynamicsProcessing on API 28+
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var fallbackEqualizer: Equalizer? = null
    private var fallbackBassBoost: BassBoost? = null

    @Synchronized
    fun attachToSession(
        audioSessionId: Int,
        mode: AudioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS
    ) {
        val effectiveMode = AudioEnhancementMode.DOLBY_ATMOS
        currentMode = effectiveMode
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) {
            return
        }
        if (boundSessionId == audioSessionId && hasActiveEffects()) {
            applyMode(effectiveMode)
            return
        }
        releaseEffects()
        boundSessionId = audioSessionId
        createAndConfigureEffects(audioSessionId, effectiveMode)
    }

    @Synchronized
    fun setMode(mode: AudioEnhancementMode) {
        val effectiveMode = AudioEnhancementMode.DOLBY_ATMOS
        currentMode = effectiveMode
        if (boundSessionId != C.AUDIO_SESSION_ID_UNSET && boundSessionId > 0) {
            if (!hasActiveEffects()) {
                createAndConfigureEffects(boundSessionId, effectiveMode)
            } else {
                applyMode(effectiveMode)
            }
        }
    }

    @Synchronized
    fun release() {
        releaseEffects()
        boundSessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private fun hasActiveEffects(): Boolean {
        return dynamicsProcessing != null || virtualizer != null || loudnessEnhancer != null || fallbackEqualizer != null
    }

    private fun createAndConfigureEffects(sessionId: Int, mode: AudioEnhancementMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dpOk = runCatching {
                val dp = createDynamicsProcessingApi28(sessionId, mode)
                dynamicsProcessing = dp
                dp.enabled = true
            }.onFailure { err ->
                Log.w(TAG, "DynamicsProcessing init failed, using Equalizer fallback: ${err.message}")
            }.isSuccess

            if (!dpOk) {
                initLegacyEqAndBass(sessionId, mode)
            }
        } else {
            initLegacyEqAndBass(sessionId, mode)
        }

        runCatching {
            val le = LoudnessEnhancer(sessionId)
            le.setTargetGain(450)
            le.enabled = true
            loudnessEnhancer = le
        }.onFailure { err ->
            Log.w(TAG, "LoudnessEnhancer unavailable for session $sessionId: ${err.message}")
        }

        runCatching {
            val virt = Virtualizer(0, sessionId)
            if (virt.strengthSupported) {
                virt.setStrength(600.toShort())
            }
            virt.enabled = true
            virtualizer = virt
        }.onFailure { err ->
            Log.w(TAG, "Virtualizer unavailable for session $sessionId: ${err.message}")
        }
    }

    private fun applyMode(mode: AudioEnhancementMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dp = dynamicsProcessing as? DynamicsProcessing
            if (dp != null) {
                runCatching { configureDynamicsProcessingApi28(dp, mode) }
            }
        }
        applyLegacyEqAndBass(mode)
        virtualizer?.let { virt ->
            runCatching {
                if (virt.strengthSupported) {
                    virt.setStrength(
                        when (mode) {
                            AudioEnhancementMode.MEDIUM -> 220
                            AudioEnhancementMode.DOLBY_ATMOS -> 600
                        }
                    )
                }
                virt.enabled = true
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun createDynamicsProcessingApi28(
        sessionId: Int,
        mode: AudioEnhancementMode
    ): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2,
            true, BAND_FREQS_HZ.size,
            true, MBC_CUTOFF_HZ.size,
            true, BAND_FREQS_HZ.size,
            true
        ).apply {
            setPreferredFrameDuration(10.0f)
        }.build()

        val dp = DynamicsProcessing(0, sessionId, config)
        configureDynamicsProcessingApi28(dp, mode)
        return dp
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun configureDynamicsProcessingApi28(
        dp: DynamicsProcessing,
        mode: AudioEnhancementMode
    ) {
        val preEqGains = when (mode) {
            // Balanced studio curve: warm low end, crisp vocal presence, zero-clipping headroom
            AudioEnhancementMode.MEDIUM -> floatArrayOf(
                0.5f, 0.8f, 0.5f, 0.0f, -0.5f, 0.5f, 1.0f, 0.8f, 0.5f, 0.3f
            )
            // Dolby Atmos soundstage curve: clean sub-bass, carved mud, ultra-clear dialogue & air without distortion
            AudioEnhancementMode.DOLBY_ATMOS -> floatArrayOf(
                2.0f, 2.5f, 1.5f, -0.8f, 0.0f, 1.2f, 2.2f, 2.0f, 1.8f, 1.5f
            )
        }

        val postEqGains = when (mode) {
            AudioEnhancementMode.MEDIUM -> floatArrayOf(
                0.0f, 0.2f, 0.0f, 0.0f, 0.0f, 0.2f, 0.5f, 0.5f, 0.3f, 0.2f
            )
            AudioEnhancementMode.DOLBY_ATMOS -> floatArrayOf(
                0.8f, 0.8f, 0.3f, -0.4f, 0.2f, 0.8f, 1.0f, 1.0f, 1.2f, 1.0f
            )
        }

        val preEq = DynamicsProcessing.Eq(true, true, BAND_FREQS_HZ.size)
        val postEq = DynamicsProcessing.Eq(true, true, BAND_FREQS_HZ.size)
        for (i in BAND_FREQS_HZ.indices) {
            preEq.getBand(i).apply {
                isEnabled = true
                cutoffFrequency = BAND_FREQS_HZ[i]
                gain = preEqGains[i]
            }
            postEq.getBand(i).apply {
                isEnabled = true
                cutoffFrequency = BAND_FREQS_HZ[i]
                gain = postEqGains[i]
            }
        }
        dp.setPreEqAllChannelsTo(preEq)
        dp.setPostEqAllChannelsTo(postEq)

        // 4-band Dynamic Range Compression: Sub-bass, Low-Mids/Mud, Vocals, Highs
        val mbc = DynamicsProcessing.Mbc(true, true, MBC_CUTOFF_HZ.size)
        val mbcConfigs = when (mode) {
            AudioEnhancementMode.MEDIUM -> listOf(
                // attackMs, releaseMs, ratio, thresholdDb, kneeDb, noiseGateDb, expanderRatio, preGainDb, postGainDb
                floatArrayOf(12f, 140f, 2.0f, -20f, 4f, -65f, 1.0f, 0.0f, 0.5f),
                floatArrayOf(10f, 110f, 1.8f, -22f, 4f, -65f, 1.0f, 0.0f, 0.3f),
                floatArrayOf(8f, 95f, 2.0f, -19f, 3f, -65f, 1.0f, 0.0f, 0.6f),
                floatArrayOf(6f, 80f, 1.8f, -22f, 4f, -65f, 1.0f, 0.0f, 0.5f)
            )
            AudioEnhancementMode.DOLBY_ATMOS -> listOf(
                floatArrayOf(8f, 160f, 2.8f, -22f, 6f, -68f, 1.0f, 0.5f, 1.0f),
                floatArrayOf(10f, 120f, 2.2f, -24f, 5f, -68f, 1.0f, 0.0f, 0.3f),
                floatArrayOf(6f, 90f, 2.6f, -20f, 4f, -68f, 1.0f, 0.5f, 1.2f),
                floatArrayOf(4f, 75f, 2.4f, -23f, 5f, -68f, 1.0f, 0.4f, 1.0f)
            )
        }
        for (i in MBC_CUTOFF_HZ.indices) {
            val cfg = mbcConfigs[i]
            mbc.getBand(i).apply {
                isEnabled = true
                cutoffFrequency = MBC_CUTOFF_HZ[i]
                attackTime = cfg[0]
                releaseTime = cfg[1]
                ratio = cfg[2]
                threshold = cfg[3]
                kneeWidth = cfg[4]
                noiseGateThreshold = cfg[5]
                expanderRatio = cfg[6]
                preGain = cfg[7]
                postGain = cfg[8]
            }
        }
        dp.setMbcAllChannelsTo(mbc)

        // Zero-distortion transparent peak limiter
        val limiter = DynamicsProcessing.Limiter(
            true,
            true,
            0,
            if (mode == AudioEnhancementMode.DOLBY_ATMOS) 0.5f else 0.3f,
            45f,
            4.0f,
            -1.5f,
            0.0f
        )
        dp.setLimiterAllChannelsTo(limiter)
        dp.setInputGainAllChannelsTo(if (mode == AudioEnhancementMode.DOLBY_ATMOS) 0.5f else 0.0f)
        dp.enabled = true
    }

    private fun initLegacyEqAndBass(sessionId: Int, mode: AudioEnhancementMode) {
        runCatching {
            val eq = Equalizer(0, sessionId)
            fallbackEqualizer = eq
            eq.enabled = true
        }
        runCatching {
            val bass = BassBoost(0, sessionId)
            fallbackBassBoost = bass
            bass.enabled = true
        }
        applyLegacyEqAndBass(mode)
    }

    private fun applyLegacyEqAndBass(mode: AudioEnhancementMode) {
        fallbackEqualizer?.let { eq ->
            runCatching {
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                for (b in 0 until bands) {
                    val centerHz = eq.getCenterFreq(b.toShort()) / 1000
                    val targetDb = when (mode) {
                        AudioEnhancementMode.MEDIUM -> when {
                            centerHz <= 120 -> 0.8f
                            centerHz in 1000..4500 -> 1.0f
                            else -> 0.2f
                        }
                        AudioEnhancementMode.DOLBY_ATMOS -> when {
                            centerHz <= 120 -> 2.2f
                            centerHz in 250..600 -> -0.5f
                            centerHz in 1200..4500 -> 2.2f
                            else -> 1.5f
                        }
                    }
                    val targetMillibels = (targetDb * 100f).toInt().coerceIn(minLevel, maxLevel).toShort()
                    eq.setBandLevel(b.toShort(), targetMillibels)
                }
                eq.enabled = true
            }
        }
        fallbackBassBoost?.let { bass ->
            runCatching {
                if (bass.strengthSupported) {
                    bass.setStrength(if (mode == AudioEnhancementMode.DOLBY_ATMOS) 450 else 180)
                }
                bass.enabled = true
            }
        }
    }

    private fun releaseEffects() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { (dynamicsProcessing as? DynamicsProcessing)?.release() }
        }
        dynamicsProcessing = null
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        runCatching { virtualizer?.release() }
        virtualizer = null
        runCatching { fallbackEqualizer?.release() }
        fallbackEqualizer = null
        runCatching { fallbackBassBoost?.release() }
        fallbackBassBoost = null
    }
}

@Composable
fun rememberCinematicAudioBinding(
    player: Player?,
    audioMode: AudioEnhancementMode = AudioEnhancementMode.DOLBY_ATMOS
): CinematicAudioEngine {
    val effectiveMode = AudioEnhancementMode.DOLBY_ATMOS
    val engine = remember(player) { CinematicAudioEngine() }

    LaunchedEffect(player, effectiveMode) {
        engine.setMode(effectiveMode)
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                engine.attachToSession(audioSessionId, effectiveMode)
            }
        }
        if (player != null) {
            player.addListener(listener)
            val sessionId = (player as? androidx.media3.exoplayer.ExoPlayer)?.audioSessionId
                ?: C.AUDIO_SESSION_ID_UNSET
            if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
                engine.attachToSession(sessionId, effectiveMode)
            }
        }
        onDispose {
            player?.removeListener(listener)
            engine.release()
        }
    }

    return engine
}
