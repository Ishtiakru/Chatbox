package com.example.util

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure maths for "straighten + enhance this crooked photo": corner parsing/detection,
 * perspective output size, level-crop after rotation and pixel enhancement.
 * Corners are always FloatArray(8) = tl.x, tl.y, tr.x, tr.y, br.x, br.y, bl.x, bl.y.
 */
object PhotoFix {

    data class AiPlan(val document: Boolean, val corners: FloatArray?, val rotateDeg: Float)

    /** Did the user ask to straighten / scan / enhance the attached picture? */
    fun wantsStraighten(text: String): Boolean {
        val t = text.lowercase()
        val strong = listOf(
            "soja", "shoja", "sojha", "straight", "straighten", "deskew", "perspective", "beka", "baka hoye",
            "সোজা", "বাঁকা", "বেঁকা", "বাকা", "বেকা", "স্ট্রেইট", "tilt", "crooked", "rotate kore thik", "level kore"
        )
        if (strong.any { t.contains(it) }) return true
        val enhance = listOf(
            "quality", "gunogoto", "gunagoto", "গুণগত", "গুনগত", "মান ভাল", "মান বাড়", "enhance", " hd", "hd kore",
            "porishkar kore", "porishkar kor", "পরিষ্কার করে", "পরিষ্কার কর", "scan kore", "scan koro", "স্ক্যান করে",
            "স্ক্যান কর", "document scan", "sharp kore", "blur thik", "unblur"
        )
        val action = listOf("dew", "daw", "dao", "dio", "de ", "koro", "kore", "করো", "করে", "দাও", "দিন", "দেও", "make", "fix", "please", "pls")
        return enhance.any { t.contains(it) } && action.any { t.contains(it) }
    }

    /**
     * Reads the vision model's answer: {"kind","corners":[[x,y]x4] in 0–1000,"rotate":deg}.
     * Corners are scaled to a [w]×[h] image and ordered; null fields when missing/implausible.
     */
    fun parsePlan(reply: String, w: Int, h: Int): AiPlan? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val o = runCatching { JSONObject(reply.substring(start, end + 1)) }.getOrNull() ?: return null
        val doc = o.optString("kind").equals("document", true)
        val arr = o.optJSONArray("corners")
        var corners: FloatArray? = null
        if (arr != null && arr.length() == 4) {
            val pts = FloatArray(8)
            var ok = true
            for (i in 0 until 4) {
                val p = arr.optJSONArray(i)
                val x = p?.optDouble(0, Double.NaN) ?: Double.NaN
                val y = p?.optDouble(1, Double.NaN) ?: Double.NaN
                if (x.isNaN() || y.isNaN()) { ok = false; break }
                pts[i * 2] = (x.coerceIn(0.0, 1000.0) / 1000.0 * w).toFloat()
                pts[i * 2 + 1] = (y.coerceIn(0.0, 1000.0) / 1000.0 * h).toFloat()
            }
            if (ok) corners = orderCorners(pts).takeIf { plausibleQuad(it, w, h) }
        }
        val rot = o.optDouble("rotate", 0.0).toFloat().takeIf { !it.isNaN() && abs(it) <= 45f } ?: 0f
        return AiPlan(doc, corners, rot)
    }

    /** Puts 4 points in tl, tr, br, bl order (by x+y and x−y extremes). */
    fun orderCorners(p: FloatArray): FloatArray {
        val idx = (0 until 4)
        val tl = idx.minBy { p[it * 2] + p[it * 2 + 1] }
        val br = idx.maxBy { p[it * 2] + p[it * 2 + 1] }
        val tr = idx.maxBy { p[it * 2] - p[it * 2 + 1] }
        val bl = idx.minBy { p[it * 2] - p[it * 2 + 1] }
        if (setOf(tl, br, tr, bl).size < 4) return p.copyOf()
        return floatArrayOf(p[tl * 2], p[tl * 2 + 1], p[tr * 2], p[tr * 2 + 1], p[br * 2], p[br * 2 + 1], p[bl * 2], p[bl * 2 + 1])
    }

    /** Convex, big enough (≥ 8 % of the picture) and not degenerate. */
    fun plausibleQuad(q: FloatArray, w: Int, h: Int): Boolean {
        var sign = 0
        for (i in 0 until 4) {
            val ax = q[i * 2]; val ay = q[i * 2 + 1]
            val bx = q[(i + 1) % 4 * 2]; val by = q[(i + 1) % 4 * 2 + 1]
            val cx = q[(i + 2) % 4 * 2]; val cy = q[(i + 2) % 4 * 2 + 1]
            val cross = (bx - ax) * (cy - by) - (by - ay) * (cx - bx)
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s == 0) return false
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return quadArea(q) >= 0.08f * w * h
    }

    fun quadArea(q: FloatArray): Float {
        var a = 0f
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            a += q[i * 2] * q[j * 2 + 1] - q[j * 2] * q[i * 2 + 1]
        }
        return abs(a) / 2f
    }

    /** Output size of the flattened page: the longer of each pair of opposite edges. */
    fun outputSize(q: FloatArray, maxSide: Int = 2400): Pair<Int, Int> {
        fun d(a: Int, b: Int) = hypot(q[a * 2] - q[b * 2], q[a * 2 + 1] - q[b * 2 + 1])
        var w = max(d(0, 1), d(3, 2))
        var h = max(d(0, 3), d(1, 2))
        val f = min(1f, maxSide / max(w, h))
        w *= f; h *= f
        return w.roundToInt().coerceAtLeast(1) to h.roundToInt().coerceAtLeast(1)
    }

    /**
     * On-device fallback: the page is the biggest region that differs from the picture's
     * border (the table / background). [argb] should be small (~256 px). Null = no page found.
     */
    fun detectDocument(argb: IntArray, w: Int, h: Int): FloatArray? {
        if (w < 16 || h < 16) return null
        val lum = IntArray(w * h) { luma(argb[it]) }
        var sum = 0L
        var n = 0
        val border = max(2, min(w, h) / 40)
        for (y in 0 until h) for (x in 0 until w) {
            if (x < border || y < border || x >= w - border || y >= h - border) { sum += lum[y * w + x]; n++ }
        }
        val bg = (sum / max(1, n)).toInt()
        var varSum = 0.0
        for (v in lum) varSum += (v - bg).toDouble() * (v - bg)
        val sd = sqrt(varSum / lum.size)
        val thr = max(28.0, sd * 0.6).toInt()
        val fg = BooleanArray(w * h) { abs(lum[it] - bg) > thr }
        // biggest 4-connected component
        val seen = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var best: IntArray? = null
        var bestCount = 0
        for (start in 0 until w * h) {
            if (!fg[start] || seen[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                if (x > 0 && fg[p - 1] && !seen[p - 1]) { seen[p - 1] = true; queue[tail++] = p - 1 }
                if (x < w - 1 && fg[p + 1] && !seen[p + 1]) { seen[p + 1] = true; queue[tail++] = p + 1 }
                if (y > 0 && fg[p - w] && !seen[p - w]) { seen[p - w] = true; queue[tail++] = p - w }
                if (y < h - 1 && fg[p + w] && !seen[p + w]) { seen[p + w] = true; queue[tail++] = p + w }
            }
            if (tail > bestCount) { bestCount = tail; best = queue.copyOf(tail) }
        }
        val comp = best ?: return null
        if (bestCount < 0.12 * w * h || bestCount > 0.97 * w * h) return null
        var tl = comp[0]; var br = comp[0]; var tr = comp[0]; var bl = comp[0]
        for (p in comp) {
            val x = p % w; val y = p / w
            if (x + y < tl % w + tl / w) tl = p
            if (x + y > br % w + br / w) br = p
            if (x - y > tr % w - tr / w) tr = p
            if (x - y < bl % w - bl / w) bl = p
        }
        val q = floatArrayOf(
            (tl % w).toFloat(), (tl / w).toFloat(), (tr % w).toFloat(), (tr / w).toFloat(),
            (br % w).toFloat(), (br / w).toFloat(), (bl % w).toFloat(), (bl / w).toFloat()
        )
        return q.takeIf { plausibleQuad(it, w, h) }
    }

    /** Biggest upright rectangle inside a w×h picture rotated by [deg] (w, h of that rectangle). */
    fun innerRectAfterRotation(w: Int, h: Int, deg: Float): Pair<Int, Int> {
        val a = Math.toRadians(abs(deg).toDouble())
        if (a < 1e-6) return w to h
        val sinA = abs(sin(a)); val cosA = abs(cos(a))
        val longSide = max(w, h).toDouble(); val shortSide = min(w, h).toDouble()
        val (wr, hr) = if (shortSide <= 2.0 * sinA * cosA * longSide || abs(sinA - cosA) < 1e-10) {
            val x = 0.5 * shortSide
            if (w >= h) (x / sinA) to (x / cosA) else (x / cosA) to (x / sinA)
        } else {
            val cos2a = cosA * cosA - sinA * sinA
            ((w * cosA - h * sinA) / cos2a) to ((h * cosA - w * sinA) / cos2a)
        }
        return wr.toInt().coerceIn(1, w) to hr.toInt().coerceIn(1, h)
    }

    /**
     * Auto-contrast: stretches the darkest 0.5 % → black and brightest 0.5 % → white.
     * [perChannel] also neutralises yellow/blue light (good for paper); photos keep colours.
     */
    fun autoLevels(argb: IntArray, perChannel: Boolean): IntArray {
        val hist = Array(3) { IntArray(256) }
        for (c in argb) {
            hist[0][(c shr 16) and 255]++; hist[1][(c shr 8) and 255]++; hist[2][c and 255]++
        }
        val n = argb.size
        fun lowHigh(hh: IntArray): Pair<Int, Int> {
            val cut = max(1, n / 200)
            var acc = 0; var lo = 0
            while (lo < 255 && acc + hh[lo] < cut) { acc += hh[lo]; lo++ }
            acc = 0; var hi = 255
            while (hi > 0 && acc + hh[hi] < cut) { acc += hh[hi]; hi-- }
            return lo to hi
        }
        val ranges = if (perChannel) hist.map { lowHigh(it) } else {
            val all = IntArray(256); for (k in 0..2) for (i in 0..255) all[i] += hist[k][i]
            val cut = max(1, 3 * n / 200)
            var acc = 0; var lo = 0
            while (lo < 255 && acc + all[lo] < cut) { acc += all[lo]; lo++ }
            acc = 0; var hi = 255
            while (hi > 0 && acc + all[hi] < cut) { acc += all[hi]; hi-- }
            List(3) { lo to hi }
        }
        val luts = ranges.map { (lo, hi) ->
            if (hi - lo < 24) IntArray(256) { it } // flat picture: leave it
            else IntArray(256) { ((it - lo) * 255f / (hi - lo)).roundToInt().coerceIn(0, 255) }
        }
        return IntArray(n) { i ->
            val c = argb[i]
            (c and -0x1000000) or (luts[0][(c shr 16) and 255] shl 16) or (luts[1][(c shr 8) and 255] shl 8) or luts[2][c and 255]
        }
    }

    /** Unsharp mask with a 3×3 box blur: crisper text and edges. */
    fun sharpen(argb: IntArray, w: Int, h: Int, amount: Float = 0.6f): IntArray {
        val out = argb.copyOf()
        if (w < 3 || h < 3) return out
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                var r = 0; var g = 0; var b = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val c = argb[i + dy * w + dx]
                    r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255
                }
                val c = argb[i]
                val cr = (c shr 16) and 255; val cg = (c shr 8) and 255; val cb = c and 255
                val nr = (cr + amount * (cr - r / 9f)).roundToInt().coerceIn(0, 255)
                val ng = (cg + amount * (cg - g / 9f)).roundToInt().coerceIn(0, 255)
                val nb = (cb + amount * (cb - b / 9f)).roundToInt().coerceIn(0, 255)
                out[i] = (c and -0x1000000) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return out
    }

    fun luma(c: Int): Int = (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000

    const val VISION_PROMPT = """Look at this photo. The user wants it straightened and enhanced like a scanner app.
If the main subject is a flat thing photographed at an angle (document, paper, page, receipt, ID card, book page, whiteboard, poster, screen, painting, photo print, sign), give its 4 outer corner points.
Coordinates are normalized 0–1000 on the full image: x from the left edge, y from the top edge.
If it is a normal scene photo (no flat subject), corners = [] and give the clockwise rotation in degrees needed to make the horizon / buildings level (0 if already level, max ±45).
Return ONLY JSON: {"kind":"document" or "photo","corners":[[x,y],[x,y],[x,y],[x,y]],"rotate":0}"""
}
