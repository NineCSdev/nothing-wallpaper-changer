package com.ninecsdev.wallpaperchanger

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.imageDecoderEnabled
import com.ninecsdev.wallpaperchanger.data.source.GridThumbnailCache
import com.ninecsdev.wallpaperchanger.data.source.SourceChanges
import com.ninecsdev.wallpaperchanger.service.ShortcutPublisher
import com.ninecsdev.wallpaperchanger.service.TilePublisher
import com.ninecsdev.wallpaperchanger.ui.thumbnails.CollectionGridWarmer
import com.ninecsdev.wallpaperchanger.ui.thumbnails.GridThumbnailFetcher
import com.ninecsdev.wallpaperchanger.ui.thumbnails.sourceStampInterceptor
import com.ninecsdev.wallpaperchanger.util.LogFile
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class WallpaperApp : Application(), SingletonImageLoader.Factory {

    @Inject lateinit var tilePublisher: TilePublisher
    @Inject lateinit var shortcutPublisher: ShortcutPublisher
    @Inject lateinit var gridThumbnailCache: GridThumbnailCache
    @Inject lateinit var collectionGridWarmer: CollectionGridWarmer
    @Inject lateinit var sourceChanges: SourceChanges

    override fun onCreate() {
        LogFile.start(this)
        super.onCreate()
        tilePublisher.start()
        shortcutPublisher.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Only network loads write it, and every image here is local
            .diskCache(null)
            // ImageDecoder sizes by target size alone, which downsamples softer than
            // BitmapFactory's power-of-two sample plus a filtered scale
            .imageDecoderEnabled(false)
            .components {
                add(collectionGridWarmer.interceptor)
                add(sourceStampInterceptor(sourceChanges))
                add(GridThumbnailFetcher.Factory(gridThumbnailCache))
            }
            .build()
}
