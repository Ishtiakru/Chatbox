package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.example.data.ai.AiImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Saira's scanner: finds the page / subject in a crooked photo (Gemini vision first,
 * on-device detection as fallback), flattens it with a perspective warp (or levels a
 * tilted scene), then boosts contrast, sharpness and resolution. The result is saved to
 * the gallery (Pictures/Chatbox).
 */
object PhotoFixer {
    private const val TAG = "PhotoFixer"
    private const val WORK_SIDE = 2400
    private const val MIN_OUT_SIDE = 1600

    data class Fixed(val uri: Uri, val width: Int, val height: Int, val how: String)

    /** [askVision] gets the (upright) photo and returns the model's raw JSON text ("" = unavailable). */
    suspend fun fix(context: Context, source: Uri, askVision: suspend (AiImage) -> String): Fixed? {
        val photo = withContext(Dispatchers.IO) { loadUpright(context, source) } ?: return null
        val aiReply = AiImagePrep.fromBitmap(photo)?.let { img -> runCatching { askVision(img) }.getOrDefault("") }.orEmpty()
        return withContext(Dispatchers.Default) {
            runCatching {
                val plan = PhotoFix.parsePlan(aiReply, photo.width, photo.height)
                var how: String
                var document = plan?.document ?: false
                val corners = plan?.corners ?: detectOnDevice(photo).also { if (it != null) document = true }
                var out: Bitmap = when {
                    corners != null -> {
                        how = if (plan?.corners != null) "AI কোণা খুঁজে পেজটা সোজা (perspective) করেছি" else "কাগজের কোণা খুঁজে সোজা করেছি"
                        warp(photo, corners)
                    }
                    plan != null && kotlin.math.abs(plan.rotateDeg) >= 0.5f -> {
                        how = "ছবিটা ${"%.1f".format(plan.rotateDeg)}° ঘুরিয়ে সমান (level) করেছি"
                        rotateLevel(photo, plan.rotateDeg)
                    }
                    else -> {
                        how = "ছবিটা আগে থেকেই সোজা ছিল — মান বাড়িয়েছি"
                        photo
                    }
                }
                // upscale small results so text stays crisp
                val side = max(out.width, out.height)
                if (side < MIN_OUT_SIDE) {
                    val f = MIN_OUT_SIDE.toFloat() / side
                    val up = Bitmap.createScaledBitmap(out, (out.width * f).toInt(), (out.height * f).toInt(), true)
                    if (out !== photo) out.recycle()
                    out = up
                }
                val enhanced = enhance(out, document)
                if (out !== photo && out !== enhanced) out.recycle()
                Triple(enhanced, how, document)
            }.onFailure { Log.w(TAG, "fix failed", it) }.getOrNull()
        }?.let { (bmp, how, _) ->
            val uri = ImageSaver.saveToGallery(context, bmp, "chatbox_scan")
            val r = uri?.let { Fixed(it, bmp.width, bmp.height, how) }
            bmp.recycle()
            photo.recycle()
            r
        }
    }

    /** Decodes ≤ [WORK_SIDE] px and applies the camera's EXIF rotation so the photo is upright. */
    private fun loadUpright(context: Context, uri: Uri): Bitmap? = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= WORK_SIDE) sample *= 2
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: return null
        val side = max(bmp.width, bmp.height)
        if (side > WORK_SIDE) {
            val f = WORK_SIDE.toFloat() / side
            val s = Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt(), (bmp.height * f).toInt(), true)
            bmp.recycle(); bmp = s
        }
        val orientation = runCatching {
            ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return bmp
        }
        val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (r !== bmp) bmp.recycle()
        r
    }.onFailure { Log.w(TAG, "load failed", it) }.getOrNull()

    private fun detectOnDevice(photo: Bitmap): FloatArray? {
        val f = 256f / max(photo.width, photo.height)
        val sw = (photo.width * f).toInt().coerceAtLeast(16)
        val sh = (photo.height * f).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(photo, sw, sh, true)
        val px = IntArray(sw * sh)
        small.getPixels(px, 0, sw, 0, 0, sw, sh)
        if (small !== photo) small.recycle()
        val q = PhotoFix.detectDocument(px, sw, sh) ?: return null
        val sx = photo.width.toFloat() / sw
        val sy = photo.height.toFloat() / sh
        return FloatArray(8) { i -> q[i] * if (i % 2 == 0) sx else sy }
    }

    /** Perspective-flattens the quad [q] (tl, tr, br, bl) into an upright rectangle. */
    private fun warp(src: Bitmap, q: FloatArray): Bitmap {
        val (w, h) = PhotoFix.outputSize(q, WORK_SIDE)
        val dst = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
        val m = Matrix()
        if (!m.setPolyToPoly(q, 0, dst, 0, 4)) return src
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Rotates a tilted scene level and crops away the empty corners. */
    private fun rotateLevel(src: Bitmap, deg: Float): Bitmap {
        val m = Matrix().apply { postRotate(deg) }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        val (iw, ih) = PhotoFix.innerRectAfterRotation(src.width, src.height, deg)
        val x = ((rotated.width - iw) / 2).coerceAtLeast(0)
        val y = ((rotated.height - ih) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(rotated, x, y, iw.coerceAtMost(rotated.width - x), ih.coerceAtMost(rotated.height - y))
        if (cropped !== rotated) rotated.recycle()
        return cropped
    }

    private fun enhance(src: Bitmap, document: Boolean): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val leveled = PhotoFix.autoLevels(px, perChannel = document)
        val sharp = PhotoFix.sharpen(leveled, w, h, if (document) 0.8f else 0.5f)
        return Bitmap.createBitmap(sharp, w, h, Bitmap.Config.ARGB_8888)
    }
}
