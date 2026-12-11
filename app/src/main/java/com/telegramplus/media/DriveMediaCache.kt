package com.telegramplus.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

@OptIn(UnstableApi::class)
object DriveMediaCache {

    private const val MAX_CACHE_BYTES = 512L * 1024L * 1024L

    @Volatile
    private var cacheInstance: SimpleCache? = null

    fun getCache(context: Context): SimpleCache {
        return cacheInstance ?: synchronized(this) {
            cacheInstance ?: run {
                val cacheDir = File(context.applicationContext.cacheDir, "media3_video_cache")
                if (!cacheDir.exists()) cacheDir.mkdirs()
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(context.applicationContext)
                SimpleCache(cacheDir, evictor, dbProvider).also { cacheInstance = it }
            }
        }
    }

    fun createCacheDataSourceFactory(
        context: Context,
        streamUrl: String = "",
        transferListener: TransferListener? = null,
        httpHeaders: Map<String, String> = emptyMap()
    ): DataSource.Factory {
        val (effectiveUa, remainingHeaders) = Media3PlayerFactory.buildEffectiveHttpHeaders(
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

        val upstreamFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, httpFactory)

        return CacheDataSource.Factory()
            .setCache(getCache(context))
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(
                CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR or
                    CacheDataSource.FLAG_BLOCK_ON_CACHE
            )
    }

    fun invalidateStreamCache(
        context: Context,
        streamUrl: String? = null,
        customCacheKey: String? = null
    ) {
        runCatching {
            val cache = getCache(context)
            if (!customCacheKey.isNullOrBlank()) {
                cache.removeResource(customCacheKey)
            }
            if (!streamUrl.isNullOrBlank() &&
                !streamUrl.startsWith("http://127.0.0.1") &&
                !streamUrl.startsWith("http://localhost")
            ) {
                cache.removeResource(streamUrl)
            }
        }
    }
}
