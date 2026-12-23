package com.balaji.provision.core

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import org.maplibre.android.MapLibre
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class BalajiApplication : Application() {

    /**
     * One process-wide Coil loader instead of Coil's implicit defaults. Catalogue images are
     * small JPEGs shown in fixed-size wells (100-124 dp rails, 1.25:1 hero), so decoding is
     * capped by Coil's size-aware resolver against those bounds rather than decoding full
     * camera-resolution bitmaps for a 100 dp thumb: fewer full-resolution decodes while
     * scrolling a grid, less memory pressure, same picture on screen. The crossfade removes
     * the pop when a thumb replaces its medallion placeholder, and explicit memory/disk
     * policies keep the last catalogue page usable offline. No network policy change:
     * images still load exactly when the app requests them.
     */
    private val balajiImageLoader: ImageLoader by lazy {
        ImageLoader.Builder(this)
            .crossfade(200)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(200L * 1024 * 1024)
                    .build()
            }
            // Most picture hosts ask for a check every hour, which left the shelves blank until each
            // one had answered. A new picture always has a new address, so the copy here is right.
            .respectCacheHeaders(false)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        // MapLibre keeps process-wide state (native library loading, thread pools) and
        // documents that getInstance() runs exactly once before any MapView is inflated.
        MapLibre.getInstance(this)
        // Set before the first AsyncImage composes; every AsyncImage/SubcomposeAsyncImage in
        // the app resolves the singleton through Coil.imageLoader(context).
        Coil.setImageLoader(balajiImageLoader)
    }
}
