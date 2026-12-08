package com.artlater.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ImageLoader {
    private val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSizeKb = (maxMemoryKb / 8).coerceAtLeast(8 * 1024)

    private val thumbCache = object : LruCache<String, Bitmap>(cacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return value.byteCount / 1024
        }
    }

    fun getCachedThumbnail(uriString: String): Bitmap? = thumbCache.get(uriString)

    fun evict(uriString: String) {
        thumbCache.remove(uriString)
    }

    suspend fun loadThumbnail(context: Context, uriString: String): Bitmap? {
        thumbCache.get(uriString)?.let { return it }
        return withContext(Dispatchers.IO) {
            val uri = Uri.parse(uriString)
            val bitmap = try {
                context.contentResolver.loadThumbnail(uri, Size(540, 810), null)
            } catch (_: Exception) {
                decodeSampled(context, uri, 600, 900)
            }
            if (bitmap != null) {
                thumbCache.put(uriString, bitmap)
            }
            bitmap
        }
    }

    suspend fun loadFullImage(context: Context, uriString: String): Bitmap? {
        return withContext(Dispatchers.IO) {
            decodeSampled(context, Uri.parse(uriString), 2048, 2048)
        }
    }

    private fun decodeSampled(context: Context, uri: Uri, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
            if (options.outWidth <= 0 || options.outHeight <= 0) return null

            var inSampleSize = 1
            while ((options.outWidth / inSampleSize) > reqW * 2 ||
                (options.outHeight / inSampleSize) > reqH * 2
            ) {
                inSampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            }
        } catch (_: Exception) {
            null
        }
    }
}
