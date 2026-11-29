package com.example.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Media host for chat photo / video / voice uploads.
 *
 * The app's Firebase project is on the Spark plan, and Cloud Storage for
 * Firebase requires the Blaze plan (since 2024-10-30), so bucket uploads are
 * impossible here. Files go to catbox.moe instead: free, anonymous, permanent
 * direct links, no API key (nothing secret embedded in the app).
 *
 * Returns the direct https URL, e.g. https://files.catbox.moe/ab12cd.mp4
 */
object MediaHost {
    private const val ENDPOINT = "https://catbox.moe/user/api.php"
    private const val MAX_BYTES = 50L * 1024 * 1024 // catbox allows 200 MB; keep mobile-friendly
    private const val CONNECT_TIMEOUT_MS = 30_000
    private const val READ_TIMEOUT_MS = 180_000

    /**
     * Photos (any size — shrunk) and small files (< ~0.9 MB: voice notes, short clips) go to the
     * Firestore photo store, which works for every signed-in user; bigger files try catbox.
     */
    private suspend fun storeSmall(context: Context, bytes: ByteArray, mime: String, ext: String): Result<String>? {
        val isImage = mime.startsWith("image/") && !mime.contains("gif")
        val payload = if (isImage) FirestoreMedia.shrinkImage(bytes) else bytes.takeIf { it.size <= FirestoreMedia.MAX_BYTES }
        payload ?: return null
        return FirestoreMedia.put(
            context, payload,
            if (isImage) "image/jpeg" else mime,
            if (isImage) "jpg" else ext
        )
    }

    private fun appContext(): Context? =
        runCatching { com.google.firebase.FirebaseApp.getInstance().applicationContext }.getOrNull()

    private fun mimeOfName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: when (ext) {
                "m4a", "aac" -> "audio/mp4"
                "jpg", "jpeg" -> "image/jpeg"
                else -> "application/octet-stream"
            }
    }

    /** Photo bytes → Firestore photo store (shrunk to fit). Used by the Shop and profile photos. */
    suspend fun uploadImageBytes(context: Context, bytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        storeSmall(context, bytes, "image/jpeg", "jpg") ?: Result.failure(IOException("ছবিটা পড়া যায়নি"))
    }

    /** Uploads the content behind [uri] (content:// or file://). */
    suspend fun upload(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            var storeError: Throwable? = null
            try {
                val mime = context.contentResolver.getType(uri) ?: mimeOfName(uri.lastPathSegment.orEmpty())
                val knownSize = querySize(context, uri)
                if (mime.startsWith("image/") || (knownSize != null && knownSize <= FirestoreMedia.MAX_BYTES)) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null) {
                        val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
                        val stored = storeSmall(context, bytes, mime, ext)
                        if (stored != null && stored.isSuccess) return@withContext stored
                        storeError = stored?.exceptionOrNull()
                    }
                }
                val size = querySize(context, uri)
                if (size != null && size > MAX_BYTES) {
                    return@withContext Result.failure(
                        IOException("File is ${size / (1024 * 1024)} MB (limit 50 MB).")
                    )
                }
                val input = context.contentResolver.openInputStream(uri)
                    ?: return@withContext Result.failure(IOException("Cannot open selected file."))
                val ext = context.contentResolver.getType(uri)
                    ?.let { android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                    ?: "bin"
                input.use { uploadStream(it, "chatbox_${System.currentTimeMillis()}.$ext", size) }
                    .let { r -> if (r.isFailure) storeError?.let { Result.failure<String>(it) } ?: r else r }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(storeError ?: e)
            }
        }

    /** Uploads a local file (recorded voice notes). */
    suspend fun upload(file: File): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (!file.exists() || file.length() == 0L) {
                return@withContext Result.failure(IOException("File is empty."))
            }
            if (file.length() > MAX_BYTES) {
                return@withContext Result.failure(IOException("File exceeds the 50 MB limit."))
            }
            val ctx = appContext()
            val mime = mimeOfName(file.name)
            var storeError: Throwable? = null
            if (ctx != null && (mime.startsWith("image/") || file.length() <= FirestoreMedia.MAX_BYTES)) {
                val stored = storeSmall(ctx, file.readBytes(), mime, file.extension.ifBlank { "bin" })
                if (stored != null && stored.isSuccess) return@withContext stored
                storeError = stored?.exceptionOrNull()
            }
            file.inputStream().use { uploadStream(it, file.name, file.length()) }
                .let { r -> if (r.isFailure) storeError?.let { Result.failure<String>(it) } ?: r else r }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Uploads in-memory bytes (Saira agent attachments → GitHub workflow assets). */
    suspend fun uploadBytes(bytes: ByteArray, fileName: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (bytes.isEmpty()) return@withContext Result.failure(IOException("File is empty."))
            if (bytes.size > MAX_BYTES) return@withContext Result.failure(IOException("File exceeds the 50 MB limit."))
            uploadStream(bytes.inputStream(), fileName, bytes.size.toLong())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun uploadStream(input: java.io.InputStream, fileName: String, length: Long?): Result<String> {
        val boundary = "----chatboxBoundary${System.currentTimeMillis()}"
        val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
        return try {
            conn.doOutput = true
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            val head = ("--$boundary\r\n" +
                        "Content-Disposition: form-data; name=\"reqtype\"\r\n\r\n" +
                        "fileupload\r\n" +
                        "--$boundary\r\n" +
                        "Content-Disposition: form-data; name=\"fileToUpload\"; filename=\"${fileName.replace("\"", "")}\"\r\n" +
                        "Content-Type: application/octet-stream\r\n\r\n").toByteArray(Charsets.UTF_8)
            val tail = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            // Stream (never buffer a whole video in memory).
            if (length != null && length >= 0) {
                conn.setFixedLengthStreamingMode(head.size + length + tail.size)
            } else {
                conn.setChunkedStreamingMode(64 * 1024)
            }
            conn.outputStream.use { out ->
                out.write(head)
                input.copyTo(out, 64 * 1024)
                out.write(tail)
                out.flush()
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.readBytes()?.toString(Charsets.UTF_8)?.trim().orEmpty()
            if (code in 200..299 && body.startsWith("https://")) {
                Result.success(body)
            } else {
                Result.failure(IOException("Upload failed (HTTP $code): ${body.take(160)}"))
            }
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun querySize(context: Context, uri: Uri): Long? = runCatching {
        if (uri.scheme == "file") return File(uri.path ?: return null).length()
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !c.isNull(idx)) c.getLong(idx) else null
            } else null
        }
    }.getOrNull()
}
