package com.example.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Saves generated videos to the user's gallery (Movies) via MediaStore, so the
 * admin can open them in any editor after the Character Director records a clip.
 */
object GallerySaver {

    /**
     * Save [videoFile] (an .mp4) into the gallery and return the Content URI,
     * or null if it could not be saved. Uses MediaStore so no storage permission
     * is required on Android 10+ (and WRITE is not needed on 13+).
     */
    fun saveVideo(context: Context, videoFile: File, displayName: String): android.net.Uri? {
        if (!videoFile.exists()) return null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Video.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_MOVIES + "/Chatbox"
                    )
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            uri?.let {
                resolver.openOutputStream(it)?.use { out ->
                    videoFile.inputStream().use { it.copyTo(out) }
                }
            }
            uri
        } catch (_: Exception) {
            null
        }
    }
}
