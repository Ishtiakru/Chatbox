package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.media.ExifInterface
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import com.example.data.repository.FirebaseProviders
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Photos / voice notes stored inside Firestore (`media/{id}`, one Blob per file, < 1 MB).
 *
 * catbox.moe stopped accepting uploads (HTTP 200 with an empty body), and Firebase Storage
 * needs a paid plan — but Firestore already works for every signed-in user, so small media
 * lives there. Each file gets a stable https address, `https://media.chatbox.app/<id>.<ext>`,
 * which passes the existing "https://" checks in the security rules; the app never fetches
 * that host over the network — [Fetcher] (Coil) and [localFile] read the Firestore document
 * and keep a copy in the cache folder.
 */
object FirestoreMedia {
    const val HOST = "media.chatbox.app"
    private const val PREFIX = "https://$HOST/"
    /** Firestore documents are capped at 1 MiB; keep room for the other fields. */
    const val MAX_BYTES = 900_000
    private val ID = Regex("^[A-Za-z0-9]{10,40}$")
    private val locks = ConcurrentHashMap<String, Mutex>()

    fun isMediaUrl(url: String?): Boolean = url?.startsWith(PREFIX) == true

    fun idOf(url: String): String? =
        url.removePrefix(PREFIX).substringBefore('?').substringBefore('.').takeIf { isMediaUrl(url) && ID.matches(it) }

    private fun extOf(url: String): String =
        url.removePrefix(PREFIX).substringBefore('?').substringAfter('.', "").filter { it.isLetterOrDigit() }.take(5).ifEmpty { "bin" }

    /** Saves [bytes] and returns its https address. */
    suspend fun put(context: Context, bytes: ByteArray, mime: String, ext: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (bytes.isEmpty()) throw IOException("File is empty.")
            if (bytes.size > MAX_BYTES) throw IOException("File is too big for the photo store (${bytes.size / 1024} KB).")
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: throw IOException("Sign in first.")
            val ref = FirebaseProviders.firestore(context).collection("media").document()
            withTimeout(60_000L) {
                ref.set(
                    mapOf(
                        "data" to Blob.fromBytes(bytes),
                        "mime" to mime.take(60),
                        "size" to bytes.size.toLong(),
                        "ownerUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val cleanExt = ext.filter { it.isLetterOrDigit() }.take(5).ifEmpty { "bin" }
            runCatching { cacheFile(context, ref.id, cleanExt).writeBytes(bytes) }
            Result.success("$PREFIX${ref.id}.$cleanExt")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun cacheFile(context: Context, id: String, ext: String): File =
        File(File(context.cacheDir, "fsmedia").apply { mkdirs() }, "$id.$ext")

    /** The file behind [url] on this phone (downloaded from Firestore once, then cached). */
    suspend fun localFile(context: Context, url: String): File? {
        val id = idOf(url) ?: return null
        val file = cacheFile(context, id, extOf(url))
        if (file.exists() && file.length() > 0) return file
        return locks.getOrPut(id) { Mutex() }.withLock {
            if (file.exists() && file.length() > 0) return@withLock file
            withContext(Dispatchers.IO) {
                runCatching {
                    val snap = withTimeout(45_000L) {
                        FirebaseProviders.firestore(context).collection("media").document(id).get().await()
                    }
                    val bytes = snap.getBlob("data")?.toBytes() ?: return@runCatching null
                    val tmp = File(file.parentFile, "${file.name}.part")
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(file)) {
                        file.writeBytes(bytes)
                        tmp.delete()
                    }
                    file
                }.getOrNull()
            }
        }
    }

    /** Bytes of a local image made small enough for [MAX_BYTES] (JPEG, upright, ≤ [maxSide] px). */
    fun shrinkImage(bytes: ByteArray, maxSide: Int = 1600, maxBytes: Int = MAX_BYTES): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var side = maxSide
        var quality = 85
        val rotation = runCatching {
            when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        repeat(6) {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            val longest = max(decoded.width, decoded.height)
            val f = if (longest > side) side.toFloat() / longest else 1f
            val matrix = Matrix().apply {
                if (f < 1f) postScale(f, f)
                if (rotation != 0f) postRotate(rotation)
            }
            val ready = if (f < 1f || rotation != 0f) {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else decoded
            val out = ByteArrayOutputStream()
            ready.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (ready !== decoded) ready.recycle()
            decoded.recycle()
            if (out.size() <= maxBytes) return out.toByteArray()
            side = (side * 0.8f).roundToInt()
            quality = (quality - 8).coerceAtLeast(55)
        }
        return null
    }

    /** Coil: loads `https://media.chatbox.app/…` pictures from Firestore. */
    class CoilFetcher(private val url: String, private val options: Options) : Fetcher {
        override suspend fun fetch(): FetchResult {
            val file = localFile(options.context, url) ?: throw IOException("Photo not found")
            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
            return SourceResult(
                source = ImageSource(Buffer().write(bytes), options.context),
                mimeType = null,
                dataSource = DataSource.DISK
            )
        }

        class Factory : Fetcher.Factory<Uri> {
            override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
                if (data.scheme == "https" && data.host == HOST) CoilFetcher(data.toString(), options) else null
        }
    }
}
