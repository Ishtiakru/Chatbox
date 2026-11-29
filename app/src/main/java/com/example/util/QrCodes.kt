package com.example.util

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * The admin's "Chatbox coding zip file" QR. A QR holds at most ~3 KB, far too little
 * for the app's source, so it carries the code's identity — repo, version, build and
 * the exact commit — which points at the matching source ZIP on GitHub
 * (https://github.com/<repo>/archive/<commit>.zip). It is generated from the running
 * build, so every update automatically gets a new QR.
 */
data class CodeQr(
    val repo: String,
    val version: String,
    val build: Int,
    val sha: String
) {
    val shortSha: String get() = sha.take(7)
    /** Source ZIP of exactly this version (falls back to main when the commit is unknown). */
    val zipUrl: String get() = "https://github.com/$repo/archive/${sha.ifBlank { "main" }}.zip"
    val commitUrl: String get() = if (sha.isBlank()) "https://github.com/$repo" else "https://github.com/$repo/commit/$sha"

    fun encode(): String = "$PREFIX|v1|repo=$repo|ver=$version|build=$build|sha=$sha"

    companion object {
        const val PREFIX = "CHATBOX-CODE"
        const val TITLE = "Chatbox coding zip file"

        fun parse(text: String?): CodeQr? {
            val t = text?.trim() ?: return null
            if (!t.startsWith("$PREFIX|")) return null
            val fields = t.split("|").drop(1).mapNotNull { part ->
                val i = part.indexOf('=')
                if (i <= 0) null else part.substring(0, i) to part.substring(i + 1)
            }.toMap()
            val repo = fields["repo"]?.takeIf { Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(it) } ?: return null
            return CodeQr(
                repo = repo,
                version = fields["ver"].orEmpty().take(40),
                build = fields["build"]?.toIntOrNull() ?: 0,
                sha = fields["sha"].orEmpty().filter { it.isLetterOrDigit() }.take(40)
            )
        }
    }
}

object QrCodes {
    /** QR modules for [text]; level H so a logo can cover the centre and it still scans. */
    fun matrix(text: String, size: Int = 512): BitMatrix =
        QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, size, size,
            mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H,
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
        )

    /** ARGB pixels (black on white) of a [BitMatrix]. */
    fun pixels(m: BitMatrix, dark: Int = 0xFF000000.toInt(), light: Int = 0xFFFFFFFF.toInt()): IntArray {
        val w = m.width
        val h = m.height
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[y * w + x] = if (m[x, y]) dark else light
        return out
    }

    fun bitmap(text: String, size: Int = 720, dark: Int = Color.BLACK): Bitmap {
        val m = matrix(text, size)
        return Bitmap.createBitmap(pixels(m, dark), m.width, m.height, Bitmap.Config.ARGB_8888)
    }

    /**
     * Reads a QR code from ARGB pixels (a photo or screenshot). Tries the normal and the
     * global binarizer and an inverted copy (light-on-dark codes). Null = no QR found.
     */
    fun decode(argb: IntArray, width: Int, height: Int): String? {
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.ALSO_INVERTED to true
        )
        val source = RGBLuminanceSource(width, height, argb)
        val attempts = listOf(
            BinaryBitmap(HybridBinarizer(source)),
            BinaryBitmap(GlobalHistogramBinarizer(source)),
            BinaryBitmap(HybridBinarizer(source.invert()))
        )
        for (b in attempts) {
            val r = runCatching { MultiFormatReader().decode(b, hints) }.getOrNull()
            if (r != null && !r.text.isNullOrEmpty()) return r.text
        }
        return null
    }

    /** Reads a QR code from a picture (scaled to ≤ 1600 px first for speed). */
    fun decode(bitmap: Bitmap): String? {
        val side = maxOf(bitmap.width, bitmap.height)
        val bmp = if (side > 1600) {
            val f = 1600f / side
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * f).toInt().coerceAtLeast(1), (bitmap.height * f).toInt().coerceAtLeast(1), true)
        } else bitmap
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val text = decode(px, bmp.width, bmp.height)
        if (bmp !== bitmap) bmp.recycle()
        return text
    }

    /** Reads a QR code from encoded image bytes (jpg / png …). */
    fun decode(bytes: ByteArray): String? = runCatching {
        val b = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val t = decode(b)
        b.recycle()
        t
    }.getOrNull()
}
