package com.swarupchanda.cleora.ui.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.Size
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.request.Options
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A small preview of a media item or file. [version] (usually the modified time) invalidates cached
 * thumbnails when the file changes.
 */
data class ThumbRequest(
    val uri: String,
    val isVideo: Boolean,
    val version: Long,
    val sizePx: Int,
)

/** Loads thumbnails through MediaStore's thumbnail cache, falling back to sampled decoding for plain files. */
class ThumbnailFetcher(
    private val data: ThumbRequest,
    private val context: Context,
) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val uri = data.uri.toUri()
        val target = data.sizePx.coerceIn(64, 1024)
        val bitmap = when {
            uri.scheme == "content" -> context.contentResolver.loadThumbnail(uri, Size(target, target), null)
            data.isVideo -> videoFrame(uri.path, target)
            else -> sampledDecode(uri.path, target)
        } ?: error("No thumbnail for ${data.uri}")
        ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    private fun videoFrame(path: String?, target: Int): Bitmap? {
        path ?: return null
        return MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(path)
            retriever.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, target, target)
        }
    }

    private fun sampledDecode(path: String?, target: Int): Bitmap? {
        path ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    class Factory(private val context: Context) : Fetcher.Factory<ThumbRequest> {
        override fun create(data: ThumbRequest, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbnailFetcher(data, context)
    }
}

class ThumbnailKeyer : Keyer<ThumbRequest> {
    override fun key(data: ThumbRequest, options: Options): String =
        "thumb:${data.uri}:${data.version}:${data.sizePx}"
}

/** CLEORA's image loader: memory cache only (thumbnails are cached by Android; content is local). */
fun cleoraImageLoader(context: PlatformContext): ImageLoader =
    ImageLoader.Builder(context)
        .components {
            add(ThumbnailFetcher.Factory(context))
            add(ThumbnailKeyer())
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context, 0.2)
                .build()
        }
        .diskCache(null)
        .crossfade(150)
        .build()
