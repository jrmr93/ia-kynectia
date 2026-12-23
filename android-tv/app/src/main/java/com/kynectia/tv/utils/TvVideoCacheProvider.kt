package com.kynectia.tv.utils

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Caché LRU en disco compartida (singleton) para videos 9:16 de ejercicios en Android TV.
 * Tope estricto de 120 MB dentro de `cacheDir` para cuidar el almacenamiento interno de la TV.
 */
@UnstableApi
object TvVideoCacheProvider {
    private const val MAX_CACHE_BYTES = 120L * 1024L * 1024L
    private const val CACHE_DIR_NAME = "kynectia_tv_video_cache"

    @Volatile
    private var simpleCache: SimpleCache? = null

    @Volatile
    private var cachedFactory: CacheDataSource.Factory? = null

    private fun getOrCreateCache(context: Context): SimpleCache {
        return simpleCache ?: synchronized(this) {
            simpleCache ?: run {
                val appCtx = context.applicationContext
                val cacheDir = File(appCtx.cacheDir, CACHE_DIR_NAME)
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(appCtx)
                SimpleCache(cacheDir, evictor, dbProvider).also { simpleCache = it }
            }
        }
    }

    fun getCacheDataSourceFactory(context: Context): CacheDataSource.Factory {
        return cachedFactory ?: synchronized(this) {
            cachedFactory ?: run {
                val appCtx = context.applicationContext
                val httpFactory = DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(6000)
                    .setReadTimeoutMs(10000)
                // Envolver con DefaultDataSource para soportar también file:// o content:// sin ClassCastException
                val upstream = DefaultDataSource.Factory(appCtx, httpFactory)
                CacheDataSource.Factory()
                    .setCache(getOrCreateCache(appCtx))
                    .setUpstreamDataSourceFactory(upstream)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .also { cachedFactory = it }
            }
        }
    }
}
