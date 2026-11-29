package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.PacificoFontFamily

/**
 * Pure timeline for the login-page mascot: the little Chatbox logo hops
 * C → h → a → t → o → x (the order the owner asked for — it leaps over the "b"),
 * winks once on the "x", then makes one big jump back to the "C" and loops.
 * Kept free of Compose so it can be unit-tested.
 */
object LogoHop {
    /** Letter indexes inside "Chatbox" that the logo lands on. */
    val PATH: IntArray = intArrayOf(0, 1, 2, 3, 5, 6)

    /**
     * Where the top of each glyph of "Chatbox" sits in Pacifico, in em units:
     * x measured from the glyph's layout box left edge, y measured up from the baseline.
     * (Read from the font's glyf table.)
     */
    private val TOP_X = floatArrayOf(0.478f, 0.314f, 0.298f, 0.341f, 0.314f, 0.260f, 0.328f)
    private val TOP_Y = floatArrayOf(0.848f, 0.940f, 0.468f, 0.873f, 0.940f, 0.467f, 0.470f)

    fun topXEm(index: Int): Float = TOP_X.getOrElse(index) { 0.3f }
    fun topYEm(index: Int): Float = TOP_Y.getOrElse(index) { 0.6f }

    const val HOP_MS = 330
    const val REST_MS = 110
    const val WINK_MS = 560
    const val HOLD_MS = 240
    const val RETURN_MS = 620
    val CYCLE_MS: Int = (PATH.size - 1) * (HOP_MS + REST_MS) + WINK_MS + HOLD_MS + RETURN_MS

    /** Height multiplier for the long jump from "x" back to "C". */
    const val RETURN_ARC = 1.45f

    /**
     * @param from letter index the logo leaves
     * @param to letter index it is heading for (same as [from] while resting)
     * @param progress 0..1 horizontal travel between them
     * @param lift 0..[RETURN_ARC] how high above the letters it is (parabola)
     * @param squash 0..1 landing squash
     * @param eyeOpen 1 = both eyes open, 0 = right eye fully shut (wink)
     */
    data class Frame(
        val from: Int,
        val to: Int,
        val progress: Float,
        val lift: Float,
        val squash: Float,
        val eyeOpen: Float
    )

    fun frameAt(timeMs: Float): Frame {
        var t = timeMs % CYCLE_MS
        if (t < 0f) t += CYCLE_MS
        for (k in 0 until PATH.size - 1) {
            if (t < HOP_MS) {
                val p = t / HOP_MS
                return Frame(PATH[k], PATH[k + 1], p, 4f * p * (1f - p), 0f, 1f)
            }
            t -= HOP_MS
            if (t < REST_MS) {
                val r = t / REST_MS
                val squash = kotlin.math.sin(r * Math.PI).toFloat()
                return Frame(PATH[k + 1], PATH[k + 1], 1f, 0f, squash, 1f)
            }
            t -= REST_MS
        }
        val last = PATH.last()
        if (t < WINK_MS) {
            val w = t / WINK_MS
            val open = when {
                w < 0.25f -> 1f - w / 0.25f
                w < 0.70f -> 0f
                else -> (w - 0.70f) / 0.30f
            }
            return Frame(last, last, 1f, 0f, 0f, open.coerceIn(0f, 1f))
        }
        t -= WINK_MS
        if (t < HOLD_MS) return Frame(last, last, 1f, 0f, 0f, 1f)
        t -= HOLD_MS
        val p = (t / RETURN_MS).coerceIn(0f, 1f)
        return Frame(last, PATH.first(), p, RETURN_ARC * 4f * p * (1f - p), 0f, 1f)
    }
}

/**
 * Big "Chatbox" script wordmark with the small logo hopping across its letters.
 * Runs for as long as it is composed (i.e. until the user logs in and the
 * login screen goes away).
 */
@Composable
fun HoppingLogoWordmark(
    modifier: Modifier = Modifier,
    text: String = "Chatbox",
    fontSize: TextUnit = 44.sp,
    brush: Brush = Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFFD16BE3))),
    logoSize: Dp = 26.dp,
    hopHeight: Dp = 18.dp,
    ringColor: Color = Color(0xFFE0E3E8),
    eyeColor: Color = Color(0xFF1C1E21)
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val transition = rememberInfiniteTransition(label = "logo_hop")
    val clock by transition.animateFloat(
        initialValue = 0f,
        targetValue = LogoHop.CYCLE_MS.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(LogoHop.CYCLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "logo_hop_clock"
    )
    val density = LocalDensity.current
    val fontPx = with(density) { fontSize.toPx() }
    val logoPx = with(density) { logoSize.toPx() }
    val hopPx = with(density) { hopHeight.toPx() }
    // Room above the line box so the logo can stand on the tall letters and jump.
    val headroom = logoSize + hopHeight * LogoHop.RETURN_ARC - with(density) { (fontPx * 0.36f).toDp() }

    Box(modifier = modifier.padding(top = headroom.coerceAtLeast(0.dp))) {
        androidx.compose.material3.Text(
            text = text,
            style = TextStyle(fontFamily = PacificoFontFamily, fontSize = fontSize, brush = brush),
            onTextLayout = { layout = it },
            modifier = Modifier.testTag("login_wordmark")
        )

        val l = layout
        if (l != null && l.layoutInput.text.length > LogoHop.PATH.max()) {
            fun anchor(i: Int): Offset {
                val box = l.getBoundingBox(i)
                val baseline = l.getLineBaseline(0)
                return Offset(box.left + LogoHop.topXEm(i) * fontPx, baseline - LogoHop.topYEm(i) * fontPx)
            }
            val anchors = remember(l) { List(l.layoutInput.text.length) { anchor(it) } }

            Surface(
                shape = CircleShape,
                color = Color.White,
                border = BorderStroke(1.dp, ringColor),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .size(logoSize)
                    .testTag("login_hopping_logo")
                    .graphicsLayer {
                        val f = LogoHop.frameAt(clock)
                        val a = anchors[f.from]
                        val b = anchors[f.to]
                        val x = a.x + (b.x - a.x) * f.progress
                        val y = a.y + (b.y - a.y) * f.progress - f.lift * hopPx
                        translationX = x - logoPx / 2f
                        translationY = y - logoPx + 1.5f
                        val s = 0.16f * f.squash
                        scaleX = 1f + s
                        scaleY = 1f - s
                        // lean into the jump direction while airborne
                        val dir = if (b.x >= a.x) 1f else -1f
                        rotationZ = if (f.from != f.to) dir * (f.progress - 0.5f) * 24f else 0f
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
            ) {
                Box(modifier = Modifier.padding(2.dp)) {
                    Image(
                        painter = painterResource(R.drawable.saira_asset_5733705484_1),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .drawWithContent {
                                drawContent()
                                val eyeOpen = LogoHop.frameAt(clock).eyeOpen
                                val w = size.width
                                val r = w * 0.052f
                                val eyeY = w * 0.47f
                                val left = Offset(w * 0.445f, eyeY)
                                val right = Offset(w * 0.575f, eyeY)
                                // left eye always open
                                drawOval(eyeColor, topLeft = Offset(left.x - r, left.y - r * 1.2f), size = Size(r * 2f, r * 2.4f))
                                if (eyeOpen > 0.18f) {
                                    val h = r * 2.4f * eyeOpen
                                    drawOval(eyeColor, topLeft = Offset(right.x - r, right.y - h / 2f), size = Size(r * 2f, h))
                                } else {
                                    // shut eye: a little curved lid
                                    drawArc(
                                        color = eyeColor,
                                        startAngle = 200f,
                                        sweepAngle = 140f,
                                        useCenter = false,
                                        topLeft = Offset(right.x - r * 1.3f, right.y - r * 0.6f),
                                        size = Size(r * 2.6f, r * 2f),
                                        style = Stroke(width = r * 0.8f, cap = StrokeCap.Round)
                                    )
                                }
                                // tiny smile that shows up with the wink
                                val smile = (1f - eyeOpen).coerceIn(0f, 1f)
                                if (smile > 0.01f) {
                                    drawArc(
                                        color = eyeColor.copy(alpha = smile),
                                        startAngle = 20f,
                                        sweepAngle = 140f,
                                        useCenter = false,
                                        topLeft = Offset(w * 0.455f, w * 0.49f),
                                        size = Size(w * 0.11f, w * 0.07f),
                                        style = Stroke(width = r * 0.7f, cap = StrokeCap.Round)
                                    )
                                }
                            }
                    )
                }
            }
        }
    }
}
