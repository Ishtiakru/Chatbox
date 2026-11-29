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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.FredokaFontFamily

/**
 * Pure timeline for the login-page logo animation. The main logo rests above the
 * wordmark, drops onto the "C", hops C → h → a → t → o → x (the order the owner asked
 * for — it leaps over the "b"), winks on the "x", then jumps back home and loops.
 * Kept free of Compose so it can be unit-tested.
 */
object LogoHop {
    /** Pseudo letter index for the logo's home spot above the wordmark. */
    const val HOME = -1

    /** Letter indexes inside "Chatbox" that the logo lands on. */
    val PATH: IntArray = intArrayOf(0, 1, 2, 3, 5, 6)

    /**
     * Top-centre of each glyph of "Chatbox" in Fredoka Bold, in em units: x from the
     * glyph's layout box left edge, y up from the baseline (read from the glyf table).
     */
    private val TOP_X = floatArrayOf(0.316f, 0.282f, 0.271f, 0.215f, 0.285f, 0.279f, 0.269f)
    private val TOP_Y = floatArrayOf(0.698f, 0.728f, 0.499f, 0.667f, 0.728f, 0.511f, 0.511f)

    fun topXEm(index: Int): Float = TOP_X.getOrElse(index) { 0.28f }
    fun topYEm(index: Int): Float = TOP_Y.getOrElse(index) { 0.6f }

    const val HOME_MS = 900
    const val DROP_MS = 420
    const val HOP_MS = 320
    const val REST_MS = 110
    const val WINK_MS = 560
    const val HOLD_MS = 220
    const val RETURN_MS = 560

    /** How big the logo is while touring the letters (1 = full size at home). */
    const val LETTER_SCALE = 0.6f
    const val DROP_ARC = 0.8f
    const val RETURN_ARC = 1.3f

    val CYCLE_MS: Int = HOME_MS + DROP_MS + REST_MS +
        (PATH.size - 1) * (HOP_MS + REST_MS) + WINK_MS + HOLD_MS + RETURN_MS

    /**
     * @param from letter index (or [HOME]) the logo leaves
     * @param to letter index (or [HOME]) it is heading for — same as [from] while resting
     * @param progress 0..1 travel between them
     * @param lift how high above the straight path it is, in hop heights
     * @param squash 0..1 landing squash
     * @param eyeOpen 1 = both eyes open, 0 = right eye shut (wink)
     * @param scale logo size multiplier
     * @param eyesAlpha the face only shows while the logo is out playing
     */
    data class Frame(
        val from: Int,
        val to: Int,
        val progress: Float,
        val lift: Float,
        val squash: Float,
        val eyeOpen: Float,
        val scale: Float,
        val eyesAlpha: Float
    )

    private fun arc(p: Float) = 4f * p * (1f - p)
    private fun lerp(a: Float, b: Float, p: Float) = a + (b - a) * p

    private fun rest(at: Int, r: Float) =
        Frame(at, at, 1f, 0f, kotlin.math.sin(r * Math.PI).toFloat(), 1f, LETTER_SCALE, 1f)

    fun frameAt(timeMs: Float): Frame {
        var t = timeMs % CYCLE_MS
        if (t < 0f) t += CYCLE_MS

        if (t < HOME_MS) return Frame(HOME, HOME, 1f, 0f, 0f, 1f, 1f, 0f)
        t -= HOME_MS

        if (t < DROP_MS) {
            val p = t / DROP_MS
            return Frame(
                HOME, PATH[0], p, DROP_ARC * arc(p), 0f, 1f,
                lerp(1f, LETTER_SCALE, p), (p / 0.3f).coerceIn(0f, 1f)
            )
        }
        t -= DROP_MS
        if (t < REST_MS) return rest(PATH[0], t / REST_MS)
        t -= REST_MS

        for (k in 0 until PATH.size - 1) {
            if (t < HOP_MS) {
                val p = t / HOP_MS
                return Frame(PATH[k], PATH[k + 1], p, arc(p), 0f, 1f, LETTER_SCALE, 1f)
            }
            t -= HOP_MS
            if (t < REST_MS) return rest(PATH[k + 1], t / REST_MS)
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
            return Frame(last, last, 1f, 0f, 0f, open.coerceIn(0f, 1f), LETTER_SCALE, 1f)
        }
        t -= WINK_MS
        if (t < HOLD_MS) return Frame(last, last, 1f, 0f, 0f, 1f, LETTER_SCALE, 1f)
        t -= HOLD_MS

        val p = (t / RETURN_MS).coerceIn(0f, 1f)
        return Frame(
            last, HOME, p, RETURN_ARC * arc(p), 0f, 1f,
            lerp(LETTER_SCALE, 1f, p), ((1f - p) / 0.3f).coerceIn(0f, 1f)
        )
    }
}

/**
 * The login page's main circular logo plus a big "Chatbox" wordmark beneath it.
 * The logo itself jumps down and hops across the letters, winks, and goes back home —
 * for as long as this is composed (i.e. until the user logs in).
 */
@Composable
fun HoppingLogoWordmark(
    modifier: Modifier = Modifier,
    text: String = "Chatbox",
    fontSize: TextUnit = 58.sp,
    brush: Brush = Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFFC86DE6))),
    logoSize: Dp = 64.dp,
    hopHeight: Dp = 22.dp,
    gap: Dp = 4.dp,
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
    val textTop = logoSize + gap
    val textTopPx = with(density) { textTop.toPx() }

    Box(modifier = modifier) {
        androidx.compose.material3.Text(
            text = text,
            style = TextStyle(
                fontFamily = FredokaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                letterSpacing = 0.5.sp,
                brush = brush
            ),
            onTextLayout = { layout = it },
            modifier = Modifier
                .padding(top = textTop)
                .testTag("login_wordmark")
        )

        val l = layout
        // Bottom-centre point the logo stands on, for each letter and for home.
        val anchors: List<Offset>? = remember(l, fontPx, textTopPx, logoPx) {
            if (l == null || l.layoutInput.text.length <= LogoHop.PATH.max()) {
                null
            } else {
                val baseline = textTopPx + l.getLineBaseline(0)
                List(l.layoutInput.text.length) { i ->
                    val box = l.getBoundingBox(i)
                    Offset(box.left + LogoHop.topXEm(i) * fontPx, baseline - LogoHop.topYEm(i) * fontPx)
                }
            }
        }
        val home = Offset((l?.size?.width ?: logoPx.toInt()).toFloat() / 2f, logoPx)
        fun point(i: Int): Offset =
            if (i == LogoHop.HOME || anchors == null) home else anchors.getOrElse(i) { home }

        Surface(
            shape = CircleShape,
            color = Color.White,
            border = BorderStroke(1.2.dp, ringColor),
            modifier = Modifier
                .size(logoSize)
                .testTag("auth_login_logo")
                .graphicsLayer {
                    val f = if (anchors == null) LogoHop.frameAt(0f) else LogoHop.frameAt(clock)
                    val a = point(f.from)
                    val b = point(f.to)
                    val x = a.x + (b.x - a.x) * f.progress
                    val y = a.y + (b.y - a.y) * f.progress - f.lift * hopPx
                    // the layer's origin is the Box's top-left; anchor the bottom-centre.
                    translationX = x - logoPx / 2f
                    translationY = y - logoPx + if (f.to == LogoHop.HOME && f.from == LogoHop.HOME) 0f else 1.5f
                    val s = 0.16f * f.squash
                    scaleX = f.scale * (1f + s)
                    scaleY = f.scale * (1f - s)
                    val dir = if (b.x >= a.x) 1f else -1f
                    rotationZ = if (f.from != f.to) dir * (f.progress - 0.5f) * 20f else 0f
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
        ) {
            Box(modifier = Modifier.padding(4.dp)) {
                Image(
                    painter = painterResource(R.drawable.saira_asset_5733705484_1),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .drawWithContent {
                            drawContent()
                            val f = LogoHop.frameAt(clock)
                            if (f.eyesAlpha <= 0.01f || anchors == null) return@drawWithContent
                            val ink = eyeColor.copy(alpha = f.eyesAlpha)
                            val w = size.width
                            val r = w * 0.05f
                            val eyeY = w * 0.47f
                            val left = Offset(w * 0.445f, eyeY)
                            val right = Offset(w * 0.575f, eyeY)
                            drawOval(ink, topLeft = Offset(left.x - r, left.y - r * 1.2f), size = Size(r * 2f, r * 2.4f))
                            if (f.eyeOpen > 0.18f) {
                                val h = r * 2.4f * f.eyeOpen
                                drawOval(ink, topLeft = Offset(right.x - r, right.y - h / 2f), size = Size(r * 2f, h))
                            } else {
                                // shut eye: a little curved lid
                                drawArc(
                                    color = ink,
                                    startAngle = 200f,
                                    sweepAngle = 140f,
                                    useCenter = false,
                                    topLeft = Offset(right.x - r * 1.3f, right.y - r * 0.6f),
                                    size = Size(r * 2.6f, r * 2f),
                                    style = Stroke(width = r * 0.8f, cap = StrokeCap.Round)
                                )
                            }
                            // tiny smile that comes with the wink
                            val smile = (1f - f.eyeOpen).coerceIn(0f, 1f) * f.eyesAlpha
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
