package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Saves pictures Chatbox makes (coding QR, straightened scans) to the gallery and shares them. */
object ImageSaver {
    private const val TAG = "ImageSaver"

    /** Saves [bitmap] into Pictures/Chatbox. Returns its gallery uri, or null on failure. */
    suspend fun saveToGallery(context: Context, bitmap: Bitmap, baseName: String, png: Boolean = false): Uri? =
        withContext(Dispatchers.IO) {
            runCatching {
                val name = "${baseName}_${System.currentTimeMillis()}.${if (png) "png" else "jpg"}"
                val mime = if (png) "image/png" else "image/jpeg"
                val resolver = context.contentResolver
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Chatbox")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
                    resolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, out)
                    } ?: return@runCatching null
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.insertImage(resolver, bitmap, name, "Chatbox")?.let { Uri.parse(it) }
                }
            }.onFailure { Log.w(TAG, "save failed", it) }.getOrNull()
        }

    /** Opens the share sheet for a saved picture. */
    fun share(context: Context, uri: Uri, text: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Log.w(TAG, "share failed", it) }
    }
}
