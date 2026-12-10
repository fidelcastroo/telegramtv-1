package com.telegramplus.media

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import java.io.FileNotFoundException
import kotlin.math.abs

@OptIn(UnstableApi::class)
object Media3PlayerFactory {

    const val PLAYER_MAX_BUFFER_MS = 50_000
    const val PLAYER_MIN_BUFFER_MS = 15_000
    const val PLAYER_PLAYBACK_START_MS = 2_500
    const val PLAYER_REBUFFER_MS = 5_000
    const val BUFFER_STALL_TIMEOUT_MS = 40_000L
    const val MAX_AUTO_RECOVER_ATTEMPTS = 3

    fun createBandwidthMeter(context: Context): DefaultBandwidthMeter {
        return DefaultBandwidthMeter.Builder(context.applicationContext)
            .setResetOnNetworkTypeChange(true)
            .build()
    }

    fun createAdaptiveTrackSelector(
        context: Context,
        preferredQualityId: String = "auto"
    ): DefaultTrackSelector {
        val adaptiveFactory = AdaptiveTrackSelection.Factory(
            6_000, // minDurationForQualityIncreaseMs
            12_000, // maxDurationForQualityDecreaseMs
            15_000, // minDurationToRetainAfterDiscardMs
            0.72f // bandwidthFraction: aggressive down-switch on weak links
        )
        val hwProfile = PlayerQualityHelper.detectHardwareVideoProfile(context)
        return DefaultTrackSelector(context.applicationContext, adaptiveFactory).apply {
            val builder = buildUponParameters()
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowVideoNonSeamlessAdaptiveness(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .setForceLowestBitrate(false)
            applyQualityConstraint(builder, preferredQualityId, hwProfile)
            setParameters(builder.build())
        }
    }

    fun applyQualityConstraintToPlayer(
        player: ExoPlayer,
        qualityId: String,
        context: Context? = null
    ) {
        val hwProfile = context?.let { PlayerQualityHelper.detectHardwareVideoProfile(it) }
        val builder = player.trackSelectionParameters.buildUpon()
        applyQualityConstraint(builder, qualityId, hwProfile)
        player.trackSelectionParameters = builder.build()
    }

    private fun applyQualityConstraint(
        builder: TrackSelectionParameters.Builder,
        qualityId: String,
        hwProfile: HardwareVideoProfile? = null
    ) {
        val maxW = hwProfile?.maxWidth ?: 3840
        val maxH = hwProfile?.maxHeight ?: 2160
        val maxFps = hwProfile?.maxFps ?: 60
        when (qualityId.lowercase()) {
            "1080p" -> builder.setMaxVideoSize(minOf(1920, maxW), minOf(1080, maxH))
                .setMaxVideoFrameRate(maxFps)
            "720p" -> builder.setMaxVideoSize(minOf(1280, maxW), minOf(720, maxH))
                .setMaxVideoFrameRate(maxFps)
            "480p" -> builder.setMaxVideoSize(minOf(854, maxW), minOf(480, maxH))
                .setMaxVideoFrameRate(maxFps)
            "360p" -> builder.setMaxVideoSize(minOf(640, maxW), minOf(360, maxH))
                .setMaxVideoFrameRate(maxFps)
            else -> {
                if (hwProfile != null) {
                    builder.setMaxVideoSize(hwProfile.maxWidth, hwProfile.maxHeight)
                        .setMaxVideoFrameRate(hwProfile.maxFps)
                } else {
                    builder.clearVideoSizeConstraints()
                }
            }
        }
    }

    fun createRenderersFactory(context: Context): DefaultRenderersFactory {
        return object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(
                ctx: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(ctx)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }.apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            setEnableDecoderFallback(true)
            forceEnableMediaCodecAsynchronousQueueing()
        }
    }

    fun configureAudioStability(player: ExoPlayer, isVideo: Boolean = true) {
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(if (isVideo) C.AUDIO_CONTENT_TYPE_MOVIE else C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player.setAudioAttributes(audioAttrs, true)
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        player.setHandleAudioBecomingNoisy(true)
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setAudioOffloadPreferences(
                TrackSelectionParameters.AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                    .build()
            )
            .build()
    }

    fun applySafeSpeed(player: ExoPlayer, speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        player.playbackParameters = if (abs(clamped - 1.0f) < 0.01f) {
            PlaybackParameters.DEFAULT
        } else {
            PlaybackParameters(clamped, 1.0f)
        }
    }

    fun createPlayerLoadControl(): LoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                PLAYER_MIN_BUFFER_MS,
                PLAYER_MAX_BUFFER_MS,
                PLAYER_PLAYBACK_START_MS,
                PLAYER_REBUFFER_MS
            )
            .setBackBuffer(15_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    fun isLocalStreamProxyUrl(url: String): Boolean {
        return url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost")
    }

    fun isLocalFileOrContentUri(url: String): Boolean {
        return url.startsWith("file://") || url.startsWith("content://") || url.startsWith("/")
    }

    fun isAdaptiveStreamUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") || lower.contains("m3u8") || lower.contains(".mpd")
    }

    fun buildEffectiveHttpHeaders(
        streamUrl: String,
        httpHeaders: Map<String, String> = emptyMap(),
        cookieLookup: ((String) -> String?)? = null
    ): Pair<String, Map<String, String>> {
        val cleanedHeaders = httpHeaders
            .filterKeys { it.isNotBlank() }
            .filterValues { it.isNotBlank() }
            .toMutableMap()

        val explicitUa = cleanedHeaders.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"

        val refererValue = cleanedHeaders.entries
            .firstOrNull { it.key.equals("Referer", ignoreCase = true) }
            ?.value
        if (!refererValue.isNullOrBlank() &&
            !cleanedHeaders.keys.any { it.equals("Origin", ignoreCase = true) }
        ) {
            runCatching {
                val uri = java.net.URI(refererValue)
                val scheme = uri.scheme
                val host = uri.host
                if (!scheme.isNullOrBlank() && !host.isNullOrBlank()) {
                    val port = if (uri.port > 0) ":${uri.port}" else ""
                    cleanedHeaders["Origin"] = "$scheme://$host$port"
                }
            }
        }

        val lookup: (String) -> String? = cookieLookup ?: { url ->
            runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull()
        }
        val existingCookieKey = cleanedHeaders.keys.firstOrNull { it.equals("Cookie", ignoreCase = true) }
        val existingCookie = existingCookieKey?.let { cleanedHeaders[it] }
        val streamCookie = if (streamUrl.startsWith("http://", ignoreCase = true) ||
            streamUrl.startsWith("https://", ignoreCase = true)
        ) {
            lookup(streamUrl)
        } else null
        val pageCookie = if (!refererValue.isNullOrBlank() && refererValue != streamUrl) {
            lookup(refererValue)
        } else null

        val mergedCookies = mergeCookieStrings(existingCookie, streamCookie, pageCookie)
        if (!mergedCookies.isNullOrBlank()) {
            if (existingCookieKey != null) {
                cleanedHeaders[existingCookieKey] = mergedCookies
            } else {
                cleanedHeaders["Cookie"] = mergedCookies
            }
        }

        val remainingHeaders = cleanedHeaders.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        return explicitUa to remainingHeaders
    }

    internal fun mergeCookieStrings(vararg rawCookies: String?): String? {
        val cookieMap = LinkedHashMap<String, String>()
        rawCookies.forEach { raw ->
            if (!raw.isNullOrBlank()) {
                raw.split(';').forEach { part ->
                    val trimmed = part.trim()
                    if (trimmed.isNotBlank() && trimmed.contains('=')) {
                        val key = trimmed.substringBefore('=').trim()
                        val value = trimmed.substringAfter('=').trim()
                        if (key.isNotBlank()) {
                            cookieMap[key] = value
                        }
                    }
                }
            }
        }
        if (cookieMap.isEmpty()) return null
        return cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun createResilientDataSourceFactory(
        context: Context,
        streamUrl: String,
        transferListener: TransferListener? = null,
        httpHeaders: Map<String, String> = emptyMap(),
        bypassCache: Boolean = false
    ): DataSource.Factory {
        if (isLocalFileOrContentUri(streamUrl)) {
            return DefaultDataSource.Factory(context)
        }
        if (isLocalStreamProxyUrl(streamUrl)) {
            val proxyHttpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(40_000)
                .setReadTimeoutMs(40_000)
                .setKeepPostFor302Redirects(true)
                .setTransferListener(transferListener)
            return DefaultDataSource.Factory(context, proxyHttpFactory)
        }
        if (bypassCache || isAdaptiveStreamUrl(streamUrl)) {
            val (effectiveUa, remainingHeaders) = buildEffectiveHttpHeaders(
                streamUrl = streamUrl,
                httpHeaders = httpHeaders
            )
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(40_000)
                .setReadTimeoutMs(40_000)
                .setKeepPostFor302Redirects(true)
                .setUserAgent(effectiveUa)
                .setTransferListener(transferListener)
            if (remainingHeaders.isNotEmpty()) {
                httpFactory.setDefaultRequestProperties(remainingHeaders)
            }
            return DefaultDataSource.Factory(context, httpFactory)
        }
        return DriveMediaCache.createCacheDataSourceFactory(
            context = context,
            streamUrl = streamUrl,
            transferListener = transferListener,
            httpHeaders = httpHeaders
        )
    }

    fun createResilientMediaSourceFactory(dataSourceFactory: DataSource.Factory): DefaultMediaSourceFactory {
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        val errorPolicy = object : DefaultLoadErrorHandlingPolicy(8) {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                val ex = loadErrorInfo.exception
                if (ex is UnrecognizedInputFormatException || ex is FileNotFoundException) {
                    return C.TIME_UNSET
                }
                if (ex is HttpDataSource.InvalidResponseCodeException &&
                    (ex.responseCode == 404 || ex.responseCode == 410 || ex.responseCode == 403 || ex.responseCode == 401)
                ) {
                    return C.TIME_UNSET
                }
                val errCount = loadErrorInfo.errorCount.coerceAtLeast(1)
                return minOf(800L * (1L shl (errCount - 1).coerceAtMost(4)), 8_000L)
            }
        }

        return DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(errorPolicy)
    }

    fun inferSafeMimeType(fileName: String?, rawMimeType: String?): String? {
        return inferSafeMimeType(fileName = fileName, rawMimeType = rawMimeType, streamUrl = null)
    }

    fun inferSafeMimeType(fileName: String?, rawMimeType: String?, streamUrl: String?): String? {
        val lowerName = fileName.orEmpty().lowercase()
        val lowerUrl = streamUrl.orEmpty().substringBefore('?').lowercase()
        return when {
            lowerName.endsWith(".m3u8") || lowerUrl.endsWith(".m3u8") ||
                rawMimeType.equals(MimeTypes.APPLICATION_M3U8, ignoreCase = true) ->
                MimeTypes.APPLICATION_M3U8
            lowerName.endsWith(".mpd") || lowerUrl.endsWith(".mpd") ||
                rawMimeType.equals(MimeTypes.APPLICATION_MPD, ignoreCase = true) ->
                MimeTypes.APPLICATION_MPD
            rawMimeType.equals(MimeTypes.AUDIO_WEBM, ignoreCase = true) ->
                MimeTypes.AUDIO_WEBM
            lowerName.endsWith(".mp3") || lowerUrl.endsWith(".mp3") ||
                rawMimeType.equals(MimeTypes.AUDIO_MPEG, ignoreCase = true) ->
                MimeTypes.AUDIO_MPEG
            lowerName.endsWith(".m4a") || lowerUrl.endsWith(".m4a") ||
                lowerName.endsWith(".alac") || lowerUrl.endsWith(".alac") ||
                rawMimeType.equals(MimeTypes.AUDIO_MP4, ignoreCase = true) ||
                rawMimeType.equals("audio/m4a", ignoreCase = true) ->
                MimeTypes.AUDIO_MP4
            lowerName.endsWith(".aac") || lowerUrl.endsWith(".aac") ||
                rawMimeType.equals(MimeTypes.AUDIO_AAC, ignoreCase = true) ->
                MimeTypes.AUDIO_AAC
            lowerName.endsWith(".flac") || lowerUrl.endsWith(".flac") ||
                rawMimeType.equals(MimeTypes.AUDIO_FLAC, ignoreCase = true) ->
                MimeTypes.AUDIO_FLAC
            lowerName.endsWith(".opus") || lowerUrl.endsWith(".opus") ||
                rawMimeType.equals(MimeTypes.AUDIO_OPUS, ignoreCase = true) ->
                MimeTypes.AUDIO_OPUS
            lowerName.endsWith(".ogg") || lowerUrl.endsWith(".ogg") ||
                lowerName.endsWith(".oga") || lowerUrl.endsWith(".oga") ||
                rawMimeType.equals(MimeTypes.AUDIO_OGG, ignoreCase = true) ->
                MimeTypes.AUDIO_OGG
            lowerName.endsWith(".wav") || lowerUrl.endsWith(".wav") ||
                rawMimeType.equals(MimeTypes.AUDIO_WAV, ignoreCase = true) ->
                MimeTypes.AUDIO_WAV
            lowerName.endsWith(".amr") || lowerUrl.endsWith(".amr") ||
                rawMimeType.equals(MimeTypes.AUDIO_AMR, ignoreCase = true) ->
                MimeTypes.AUDIO_AMR
            lowerName.endsWith(".mka") || lowerUrl.endsWith(".mka") ||
                rawMimeType.equals(MimeTypes.AUDIO_MATROSKA, ignoreCase = true) ->
                MimeTypes.AUDIO_MATROSKA
            lowerName.endsWith(".mkv") || lowerUrl.endsWith(".mkv") ||
                rawMimeType.equals(MimeTypes.VIDEO_MATROSKA, ignoreCase = true) ->
                MimeTypes.VIDEO_MATROSKA
            lowerName.endsWith(".webm") || lowerUrl.endsWith(".webm") ||
                rawMimeType.equals(MimeTypes.VIDEO_WEBM, ignoreCase = true) ->
                MimeTypes.VIDEO_WEBM
            lowerName.endsWith(".ts") || lowerName.endsWith(".m2ts") || lowerUrl.endsWith(".ts") ->
                MimeTypes.VIDEO_MP2T
            lowerName.endsWith(".mp4") || lowerName.endsWith(".m4v") ||
                lowerUrl.endsWith(".mp4") || lowerUrl.endsWith(".m4v") ->
                MimeTypes.VIDEO_MP4
            else -> null // Let DefaultExtractorsFactory sniff MOV/AVI/other containers safely
        }
    }

    fun describePlaybackError(error: PlaybackException): String {
        val causeMsg = error.cause?.localizedMessage?.takeIf { it.isNotBlank() }
        val base = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Akış bağlantısı zaman aşımına uğradı"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "Akış sunucusu yanıt vermedi"
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                "Video kapsayıcısı çözümlenemedi"
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "Video veya ses kodeği cihazda açılamadı"
            else -> error.localizedMessage?.takeIf { it.isNotBlank() } ?: "Akış kaynağı açılamadı"
        }
        return if (!causeMsg.isNullOrBlank() && !base.contains(causeMsg, ignoreCase = true)) {
            "$base ($causeMsg)"
        } else {
            base
        }
    }
}

@Composable
fun ImmersiveVideoSystemBars() {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = context as? Activity ?: return
    val hwProfile = PlayerQualityHelper.detectHardwareVideoProfile(context)

    DisposableEffect(activity, view, hwProfile.supportsHdr) {
        val window = activity.window
        val prevCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && window != null) {
            window.attributes.layoutInDisplayCutoutMode
        } else 0
        val prevColorMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && window != null) {
            window.colorMode
        } else 0
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hwProfile.supportsHdr) {
                runCatching { window.colorMode = ActivityInfo.COLOR_MODE_HDR }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, true)
                controller?.show(WindowInsetsCompat.Type.systemBars())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && hwProfile.supportsHdr) {
                    runCatching { window.colorMode = prevColorMode }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = prevCutoutMode
                    }
                }
            }
        }
    }
}
