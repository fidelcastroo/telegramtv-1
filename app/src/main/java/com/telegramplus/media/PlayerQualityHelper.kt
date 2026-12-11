package com.telegramplus.media

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.os.Build
import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi

data class HardwareVideoProfile(
    val maxWidth: Int = 3840,
    val maxHeight: Int = 2160,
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

        val resolvedMaxW = if (hwMaxWidth > 0) hwMaxWidth.coerceIn(640, 3840) else 3840
        val resolvedMaxH = if (hwMaxHeight > 0) hwMaxHeight.coerceIn(360, 2160) else 2160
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
}
