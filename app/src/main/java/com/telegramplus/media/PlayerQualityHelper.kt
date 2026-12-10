package com.telegramplus.media

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

data class VideoQualityOption(
    val id: String,
    val label: String,
    val heightPx: Int
)

data class HardwareVideoProfile(
    val maxWidth: Int = 1920,
    val maxHeight: Int = 1080,
    val maxFps: Int = 60,
    val supportsHdr10Plus: Boolean = false,
    val supportsHdr10: Boolean = false,
    val supportsHlg: Boolean = false,
    val supportsDolbyVision: Boolean = false
) {
    val supportsHdr: Boolean
        get() = supportsHdr10Plus || supportsHdr10 || supportsHlg || supportsDolbyVision
}

object PlayerQualityHelper {

    @Volatile
    private var cachedProfile: HardwareVideoProfile? = null

    fun detectHardwareVideoProfile(context: Context): HardwareVideoProfile {
        cachedProfile?.let { return it }

        var supportsHdr10Plus = false
        var supportsHdr10 = false
        var supportsHlg = false
        var supportsDolbyVision = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                val dm = context.applicationContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
                val hdrCaps = display?.hdrCapabilities
                val types = hdrCaps?.supportedHdrTypes ?: IntArray(0)
                for (t in types) {
                    when (t) {
                        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> supportsDolbyVision = true
                        Display.HdrCapabilities.HDR_TYPE_HDR10 -> supportsHdr10 = true
                        Display.HdrCapabilities.HDR_TYPE_HLG -> supportsHlg = true
                        else -> {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                t == Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS
                            ) {
                                supportsHdr10Plus = true
                            }
                        }
                    }
                }
            }
        }

        var hwMaxWidth = 0
        var hwMaxHeight = 0
        var hwMaxFps = 0

        runCatching {
            val codecInfos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            val targetMimes = listOf(MimeTypes.VIDEO_H265, MimeTypes.VIDEO_H264)
            for (info in codecInfos) {
                if (info.isEncoder) continue
                val isHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    !info.isSoftwareOnly
                } else {
                    val lower = info.name.lowercase()
                    !lower.startsWith("omx.google.") &&
                        !lower.startsWith("c2.android.") &&
                        !lower.contains(".sw.")
                }
                if (!isHardware) continue

                for (mime in targetMimes) {
                    if (info.supportedTypes.any { it.equals(mime, ignoreCase = true) }) {
                        val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull()
                        val vc = caps?.videoCapabilities ?: continue
                        val w = vc.supportedWidths.upper
                        val h = vc.supportedHeights.upper
                        val fps = vc.supportedFrameRates.upper.toInt()
                        if (w * h > hwMaxWidth * hwMaxHeight) {
                            hwMaxWidth = w
                            hwMaxHeight = h
                        }
                        if (fps > hwMaxFps) {
                            hwMaxFps = fps
                        }
                    }
                }
            }
        }

        val resolvedMaxW = if (hwMaxWidth > 0) hwMaxWidth.coerceIn(640, 3840) else 1920
        val resolvedMaxH = if (hwMaxHeight > 0) hwMaxHeight.coerceIn(360, 2160) else 1080
        val resolvedMaxFps = if (hwMaxFps > 0) hwMaxFps.coerceIn(24, 120) else 60

        val profile = HardwareVideoProfile(
            maxWidth = resolvedMaxW,
            maxHeight = resolvedMaxH,
            maxFps = resolvedMaxFps,
            supportsHdr10Plus = supportsHdr10Plus,
            supportsHdr10 = supportsHdr10,
            supportsHlg = supportsHlg,
            supportsDolbyVision = supportsDolbyVision
        )
        cachedProfile = profile
        return profile
    }

    @OptIn(UnstableApi::class)
    fun createQualityTrackSelector(context: Context): DefaultTrackSelector {
        val profile = detectHardwareVideoProfile(context)
        return DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setMaxVideoSize(profile.maxWidth, profile.maxHeight)
                    .setMaxVideoFrameRate(profile.maxFps)
            )
        }
    }

    @OptIn(UnstableApi::class)
    fun extractAvailableVideoQualities(tracks: Tracks): List<VideoQualityOption> {
        val heights = sortedSetOf<Int>(reverseOrder())
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO) {
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    if (format.height > 0) {
                        heights.add(format.height)
                    }
                }
            }
        }
        val options = mutableListOf<VideoQualityOption>()
        options.add(VideoQualityOption("auto", "Otomatik", 0))
        for (h in heights) {
            val label = when {
                h >= 2160 -> "4K (${h}p)"
                h >= 1440 -> "1440p"
                h >= 1080 -> "1080p (FHD)"
                h >= 720 -> "720p (HD)"
                h >= 480 -> "480p (SD)"
                else -> "${h}p"
            }
            if (options.none { it.heightPx == h }) {
                options.add(VideoQualityOption("h_$h", label, h))
            }
        }
        return options
    }

    @OptIn(UnstableApi::class)
    fun applyVideoQuality(trackSelector: DefaultTrackSelector, qualityId: String) {
        val paramsBuilder = trackSelector.buildUponParameters()
        if (qualityId == "auto") {
            val profile = cachedProfile
            if (profile != null) {
                paramsBuilder
                    .setMaxVideoSize(profile.maxWidth, profile.maxHeight)
                    .setMaxVideoFrameRate(profile.maxFps)
                    .setMinVideoSize(0, 0)
            } else {
                paramsBuilder
                    .clearVideoSizeConstraints()
                    .setMaxVideoSize(1920, 1080)
            }
        } else if (qualityId.startsWith("h_")) {
            val h = qualityId.removePrefix("h_").toIntOrNull() ?: 0
            if (h > 0) {
                paramsBuilder
                    .setMaxVideoSize(Int.MAX_VALUE, h)
                    .setMinVideoSize(0, (h - 20).coerceAtLeast(0))
            }
        }
        trackSelector.setParameters(paramsBuilder)
    }
}
