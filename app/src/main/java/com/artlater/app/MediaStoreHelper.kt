package com.artlater.app

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore

sealed class MediaDeleteResult {
    object Deleted : MediaDeleteResult()
    data class NeedPermission(val intentSender: IntentSender) : MediaDeleteResult()
    object Failed : MediaDeleteResult()
}

object MediaStoreHelper {
    private const val ALBUM_NAME = "稍后再看"

    fun saveScreenshot(context: Context, workId: String, bitmap: Bitmap): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${workId}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM_NAME")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return try {
            val stream = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Cannot open output stream for $uri")
            stream.use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                if (!ok) throw IllegalStateException("Bitmap compression failed")
            }
            val doneValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)
            uri
        } catch (_: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            null
        }
    }

    fun deleteImage(context: Context, uriString: String): MediaDeleteResult {
        if (uriString.isBlank()) return MediaDeleteResult.Deleted
        val uri = Uri.parse(uriString)
        val resolver = context.contentResolver
        return try {
            resolver.delete(uri, null, null)
            MediaDeleteResult.Deleted
        } catch (_: SecurityException) {
            try {
                val pendingIntent = MediaStore.createDeleteRequest(resolver, listOf(uri))
                MediaDeleteResult.NeedPermission(pendingIntent.intentSender)
            } catch (_: Exception) {
                MediaDeleteResult.Failed
            }
        } catch (_: Exception) {
            MediaDeleteResult.Deleted
        }
    }
}
