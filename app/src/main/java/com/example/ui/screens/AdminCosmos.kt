package com.example.ui.screens

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SparkCommandProposal
import com.example.data.ai.GeminiKeyPool
import com.example.data.ai.GeminiModelQuota
import com.example.data.ai.SairaAiClient
import com.example.data.model.SparkAppearance
import com.example.data.model.SparkCustomMenu
import com.example.data.model.SparkDynamicConfig
import com.example.data.model.UserProfile
import com.example.data.repository.SparkAdminRepository
import com.example.data.repository.TimeCapsule
import com.example.ui.components.MessengerAvatar
import com.example.ui.i18n.Text
import com.example.util.friendlyFirestoreMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// ───────────────────────────── palette ─────────────────────────────
private val SpaceDeep = Color(0xFF070514)
private val SpaceMid = Color(0xFF1A1240)
private val SpaceGlow = Color(0xFF3B2A8C)
private val StarOnline = Color(0xFF4ADE80)
private val StarToday = Color(0xFFFBBF24)
private val StarWeek = Color(0xFFA78BFA)
private val StarDormant = Color(0xFF8B8FB8)
private val CardDark = Color(0xFF120D2B)
private val CardDarkBorder = Color(0xFF2E2463)
private val InkOnDark = Color(0xFFEDEBFF)
private val InkOnDarkMuted = Color(0xFFA9A3D6)

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

/** Orbit ring for a user: 0 = Chatbox open now, 1 = active today, 2 = this week, 3 = dormant. */
private fun ringOf(p: UserProfile, now: Long): Int = when {
    p.online && p.lastActiveAtMs > 0L && now - p.lastActiveAtMs < 150_000L -> 0
    p.lastActiveAtMs > 0L && now - p.lastActiveAtMs < DAY -> 1
    p.lastActiveAtMs > 0L && now - p.lastActiveAtMs < 7 * DAY -> 2
    else -> 3
}

private data class CosmosStar(val profile: UserProfile, val ring: Int, val baseAngle: Float)

private val RING_RADIUS = floatArrayOf(0.30f, 0.52f, 0.73f, 0.94f)
// Inner orbits turn faster; the two outer ones counter-rotate.
private val RING_SPEED = floatArrayOf(1.6f, 1.0f, -0.55f, -0.3f)
private const val TILT = 0.58f

private fun starPosition(star: CosmosStar, spin: Float, center: Offset, radius: Float): Offset {
    val a = Math.toRadians((star.baseAngle + spin * RING_SPEED[star.ring]).toDouble())
    val r = radius * RING_RADIUS[star.ring]
    return Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat() * TILT)
}

/**
 * The Cosmos: every Chatbox user is a star orbiting the app. Who has Chatbox open right now glows green
 * on the inner orbit, today's visitors drift in amber, this week's in lavender, sleepers fade outside.
 * Live — a star jumps orbits the moment that person opens or closes the app. Tap a star to see who.
 */
@Composable
internal fun CosmosHero(profiles: List<UserProfile>, nowMs: Long, adminName: String) {
    val stars = remember(profiles, nowMs / 30_000L) {
        profiles.map { p ->
            CosmosStar(p, ringOf(p, nowMs), ((p.uid.hashCode().toLong() and 0xffff) % 360).toFloat())
        }
    }
    val online = stars.count { it.ring == 0 }
    val today = stars.count { it.ring <= 1 }
    val week = stars.count { it.ring <= 2 }

    // Live arrivals: "✨ Borsha just opened Chatbox".
    val arrivals = remember { mutableStateListOf<String>() }
    var knownOnline by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(stars) {
        val now = stars.filter { it.ring == 0 }.map { it.profile.uid }.toSet()
        val before = knownOnline
        if (before != null) {
            stars.filter { it.ring == 0 && it.profile.uid !in before }.forEach {
                arrivals.add(0, "✨ ${it.profile.displayName} এইমাত্র Chatbox খুলেছে")
            }
            stars.filter { it.ring != 0 && it.profile.uid in before }.forEach {
                arrivals.add(0, "🌙 ${it.profile.displayName} অ্যাপ থেকে বেরিয়ে গেছে")
            }
            while (arrivals.size > 3) arrivals.removeAt(arrivals.lastIndex)
        }
        knownOnline = now
    }

    val transition = rememberInfiniteTransition(label = "cosmos")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(120_000, easing = LinearEasing)), label = "spin"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.82f, targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(1_300), RepeatMode.Reverse), label = "pulse"
    )
    val twinkle by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4_000, easing = LinearEasing)), label = "twinkle"
    )
    val spinNow by rememberUpdatedState(spin)
    val starsNow by rememberUpdatedState(stars)
    var selectedUid by remember { mutableStateOf<String?>(null) }
    val measurer = rememberTextMeasurer()
    val dust = remember { List(70) { i -> Triple(((i * 7919) % 1000) / 1000f, ((i * 104729) % 1000) / 1000f, (i % 5) / 5f) } }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = SpaceDeep,
        border = BorderStroke(1.dp, CardDarkBorder),
        modifier = Modifier.fillMaxWidth().testTag("admin_cosmos_hero")
    ) {
        Column(
            modifier = Modifier
                .background(Brush.verticalGradient(listOf(SpaceMid, SpaceDeep, SpaceDeep)))
                .padding(18.dp)
        ) {
            Text("CHATBOX COSMOS", color = InkOnDarkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text(
                text = "স্বাগতম, ${adminName.ifBlank { "Admin" }}",
                color = InkOnDark,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (online > 0) "এই মুহূর্তে $online জন আপনার মহাবিশ্বে জেগে আছে" else "মহাবিশ্ব এখন ঘুমিয়ে — কেউ অ্যাপে নেই",
                color = InkOnDarkMuted,
                style = MaterialTheme.typography.bodySmall
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { tap ->
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val radius = minOf(size.width / 2f, size.height / 2f / TILT) * 0.96f
                            val hit = starsNow.minByOrNull { s ->
                                val p = starPosition(s, spinNow, c, radius)
                                hypot(p.x - tap.x, p.y - tap.y)
                            }
                            val hp = hit?.let { starPosition(it, spinNow, c, radius) }
                            selectedUid = if (hit != null && hp != null && hypot(hp.x - tap.x, hp.y - tap.y) < 36.dp.toPx()) {
                                if (selectedUid == hit.profile.uid) null else hit.profile.uid
                            } else null
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(270.dp)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val radius = minOf(size.width / 2f, size.height / 2f / TILT) * 0.96f
                    // star dust
                    dust.forEach { (x, y, phase) ->
                        val a = 0.15f + 0.35f * (0.5f + 0.5f * sin((twinkle + phase) * 6.283f))
                        drawCircle(Color.White.copy(alpha = a), radius = 1.2.dp.toPx(), center = Offset(x * size.width, y * size.height))
                    }
                    // orbits
                    RING_RADIUS.forEachIndexed { i, f ->
                        val rw = radius * f
                        drawOval(
                            color = listOf(StarOnline, StarToday, StarWeek, StarDormant)[i].copy(alpha = 0.16f),
                            topLeft = Offset(c.x - rw, c.y - rw * TILT),
                            size = Size(rw * 2, rw * 2 * TILT),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    // core: the app
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(SpaceGlow.copy(alpha = 0.9f), Color.Transparent),
                            center = c, radius = 46.dp.toPx() * pulse
                        ),
                        radius = 46.dp.toPx() * pulse, center = c
                    )
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color.White, Color(0xFFC4B5FD)), center = c, radius = 14.dp.toPx()),
                        radius = 14.dp.toPx(), center = c
                    )
                    // users
                    starsNow.sortedByDescending { it.ring }.forEach { s ->
                        val p = starPosition(s, spinNow, c, radius)
                        val (col, r) = when (s.ring) {
                            0 -> StarOnline to 6.dp.toPx()
                            1 -> StarToday to 4.5.dp.toPx()
                            2 -> StarWeek to 3.5.dp.toPx()
                            else -> StarDormant.copy(alpha = 0.55f) to 2.6.dp.toPx()
                        }
                        if (s.ring == 0) {
                            drawCircle(
                                brush = Brush.radialGradient(listOf(col.copy(alpha = 0.55f), Color.Transparent), center = p, radius = r * 3.2f * pulse),
                                radius = r * 3.2f * pulse, center = p
                            )
                        }
                        drawCircle(col, radius = r, center = p)
                        drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 0.38f, center = p)
                        val selected = s.profile.uid == selectedUid
                        if (selected) drawCircle(Color.White, radius = r + 5.dp.toPx(), center = p, style = Stroke(1.5.dp.toPx()))
                        if (s.ring == 0 || selected) {
                            drawText(
                                textMeasurer = measurer,
                                text = s.profile.displayName.substringBefore(' ').take(12),
                                topLeft = Offset(p.x + r + 4.dp.toPx(), p.y - 7.dp.toPx()),
                                style = TextStyle(color = InkOnDark, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                            )
                        }
                    }
                }
            }

            val selected = stars.firstOrNull { it.profile.uid == selectedUid }
            if (selected != null) {
                Surface(shape = RoundedCornerShape(16.dp), color = CardDark, border = BorderStroke(1.dp, CardDarkBorder)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        MessengerAvatar(label = selected.profile.displayName, size = 36.dp, photoUrl = selected.profile.photoUrl, showOnlineDot = selected.ring == 0)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(selected.profile.displayName, color = InkOnDark, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = when {
                                    selected.ring == 0 -> "এখন Chatbox-এ আছে"
                                    selected.profile.lastActiveAtMs > 0L -> lastActiveLabel(selected.profile.lastActiveAtMs, nowMs)
                                    else -> "পুরনো ভার্সন — উপস্থিতি জানা নেই"
                                } + if (selected.profile.shortId.isNotBlank()) " · ID ${selected.profile.shortId}" else "",
                                color = InkOnDarkMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            arrivals.forEach { line ->
                Text(line, color = InkOnDark, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 1.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CosmosStat("এখন", online, StarOnline, Modifier.weight(1f))
                CosmosStat("আজ", today, StarToday, Modifier.weight(1f))
                CosmosStat("৭ দিনে", week, StarWeek, Modifier.weight(1f))
                CosmosStat("মোট", stars.size, StarDormant, Modifier.weight(1f))
            }
            if (profiles.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "ইউজার তালিকা লোড হচ্ছে… (উপরের Verify চাপলে অ্যাডমিন অনুমতি নতুন হয়)",
                    color = InkOnDarkMuted, style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun CosmosStat(label: String, value: Int, color: Color, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(14.dp), color = CardDark, border = BorderStroke(1.dp, color.copy(alpha = 0.35f)), modifier = modifier) {
        Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(label, color = InkOnDarkMuted, fontSize = 11.sp)
        }
    }
}

// ───────────────────────────── AI heartbeat ─────────────────────────────

internal data class AiPulse(val modelsReady: Int, val modelsTotal: Int, val keysReady: Int, val lastPingMs: Long?)

/**
 * Saira's heartbeat: every ping is drawn as an ECG beat — a fast answer is a tall, sharp beat,
 * a slow one a weak beat, a failure a red flatline. Plus which AI models are awake right now.
 */
@Composable
internal fun AiHeartbeatCard(onPulse: (AiPulse) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val samples = remember { mutableStateListOf<Long>() } // ms; -1 = failed
    var pinging by remember { mutableStateOf(false) }
    var keysReady by remember { mutableIntStateOf(-1) }
    var refresh by remember { mutableIntStateOf(0) }
    val models = GeminiModelQuota.CHAT_MODELS
    val ready = remember(refresh) { models.map { it to GeminiModelQuota.modelUsable(it) } }

    fun publish() = onPulse(AiPulse(ready.count { it.second }, models.size, keysReady.coerceAtLeast(0), samples.lastOrNull()))

    fun ping() {
        if (pinging) return
        pinging = true
        scope.launch {
            val start = System.currentTimeMillis()
            val reply = withTimeoutOrNull(25_000L) {
                runCatching { SairaAiClient.complete("Reply with exactly one word: alive", emptyList(), "ping") }.getOrNull()
            }
            val ms = System.currentTimeMillis() - start
            samples.add(if (!reply.isNullOrBlank()) ms else -1L)
            while (samples.size > 10) samples.removeAt(0)
            refresh++
            pinging = false
            publish()
        }
    }

    LaunchedEffect(Unit) {
        keysReady = withContext(Dispatchers.IO) { runCatching { GeminiKeyPool(context).availableKeys().size }.getOrDefault(0) }
        publish()
        ping()
    }

    val beat = rememberInfiniteTransition(label = "ecg")
    val sweep by beat.animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearEasing)), label = "sweep")

    DarkCard(title = "Saira-র হৃদস্পন্দন", subtitle = "AI কতটা জীবিত — প্রতিটা পিং একটা হার্টবিট") {
        Canvas(modifier = Modifier.fillMaxWidth().height(86.dp).testTag("admin_ai_ecg")) {
            val mid = size.height * 0.62f
            // grid
            for (x in 0..20) drawLine(Color(0x1438F2A0), Offset(size.width * x / 20f, 0f), Offset(size.width * x / 20f, size.height), 1f)
            for (y in 0..5) drawLine(Color(0x1438F2A0), Offset(0f, size.height * y / 5f), Offset(size.width, size.height * y / 5f), 1f)
            val n = 10
            val seg = size.width / n
            val list = List(n - samples.size) { 0L } + samples
            val path = Path().apply { moveTo(0f, mid) }
            val red = Path()
            list.forEachIndexed { i, v ->
                val x0 = i * seg
                when {
                    v == 0L -> path.lineTo(x0 + seg, mid)
                    v < 0L -> {
                        path.lineTo(x0 + seg, mid)
                        red.moveTo(x0, mid); red.lineTo(x0 + seg, mid)
                    }
                    else -> {
                        // faster → taller: 400 ms ≈ full height, 8 s ≈ tiny
                        val h = (size.height * 0.58f * (1f - ((v - 400f) / 7_600f).coerceIn(0f, 0.85f)))
                        path.lineTo(x0 + seg * 0.30f, mid)
                        path.lineTo(x0 + seg * 0.38f, mid + 6f)
                        path.lineTo(x0 + seg * 0.46f, mid - h)
                        path.lineTo(x0 + seg * 0.54f, mid + h * 0.3f)
                        path.lineTo(x0 + seg * 0.62f, mid)
                        path.lineTo(x0 + seg * 0.78f, mid - 5f)
                        path.lineTo(x0 + seg, mid)
                    }
                }
            }
            drawPath(path, StarOnline, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
            drawPath(red, Color(0xFFF87171), style = Stroke(width = 2.6.dp.toPx()))
            drawCircle(Brush.radialGradient(listOf(StarOnline, Color.Transparent), radius = 9.dp.toPx(), center = Offset(sweep * size.width, mid)), 9.dp.toPx(), Offset(sweep * size.width, mid))
        }
        val last = samples.lastOrNull()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when {
                    pinging -> "পিং যাচ্ছে…"
                    last == null -> "এখনো পিং হয়নি"
                    last < 0 -> "শেষ পিং ব্যর্থ — AI সাড়া দেয়নি"
                    else -> "শেষ উত্তর ${"%.1f".format(Locale.US, last / 1000f)} সেকেন্ডে"
                },
                color = InkOnDark, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { ping() },
                enabled = !pinging,
                colors = ButtonDefaults.buttonColors(containerColor = StarOnline, contentColor = SpaceDeep)
            ) { Text(if (pinging) "…" else "Ping") }
        }
        Text(
            "মডেল জেগে আছে ${ready.count { it.second }}/${models.size}" + if (keysReady >= 0) " · চাবি প্রস্তুত $keysReady" else "",
            color = InkOnDarkMuted, style = MaterialTheme.typography.labelMedium
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ready.forEach { (m, ok) ->
                Surface(shape = CircleShape, color = (if (ok) StarOnline else Color(0xFFF87171)).copy(alpha = 0.14f)) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(if (ok) StarOnline else Color(0xFFF87171), CircleShape))
                        Spacer(Modifier.width(5.dp))
                        Text(m.removePrefix("gemini-"), color = InkOnDark, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

// ───────────────────────────── App weather ─────────────────────────────

/** Saira presents the app's state as a weather forecast, from real numbers only. */
@Composable
internal fun AppWeatherCard(profiles: List<UserProfile>, nowMs: Long, pulse: AiPulse?) {
    val scope = rememberCoroutineScope()
    val online = profiles.count { ringOf(it, nowMs) == 0 }
    val today = profiles.count { ringOf(it, nowMs) <= 1 }
    val week = profiles.count { ringOf(it, nowMs) <= 2 }
    val aiDown = pulse != null && (pulse.modelsReady == 0 || pulse.lastPingMs == -1L)
    val (icon, mood) = when {
        aiDown -> "⛈️" to "ঝড়ো — AI ঘুমিয়ে"
        online == 0 && today == 0 -> "🌙" to "নিস্তব্ধ রাত"
        pulse != null && pulse.modelsReady * 2 < pulse.modelsTotal -> "⛅" to "মেঘলা — AI অর্ধেক শক্তিতে"
        online >= 3 -> "🔥" to "জমজমাট রোদ"
        else -> "☀️" to "ঝলমলে রোদ"
    }
    var forecast by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    val fallback = "আজ Chatbox-এর আকাশে $icon $mood। এই মুহূর্তে $online জন অনলাইন, আজ এসেছে $today জন, সাত দিনে $week জন, মোট ${profiles.size} জন।" +
        (pulse?.let { " AI মডেল জেগে ${it.modelsReady}/${it.modelsTotal}টা।" } ?: "")

    DarkCard(title = "অ্যাপের আবহাওয়া", subtitle = "Saira আসল সংখ্যা দেখে পূর্বাভাস দেয়") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 44.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(mood, color = InkOnDark, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("তাপমাত্রা: $online জন অনলাইন · আর্দ্রতা: আজ $today জন", color = InkOnDarkMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (forecast.isNotBlank()) {
            Surface(shape = RoundedCornerShape(14.dp), color = SpaceDeep) {
                Text(forecast, color = InkOnDark, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp).testTag("admin_weather_forecast"))
            }
        }
        OutlinedButton(
            onClick = {
                loading = true
                scope.launch {
                    val prompt = """
                        You are Saira, presenting the Chatbox app's state like a TV weather forecast for the admin.
                        Write in Bengali, 3-4 short playful lines. Use ONLY these real numbers, invent nothing:
                        online now = $online, active today = $today, active this week = $week, total users = ${profiles.size},
                        AI models awake = ${pulse?.modelsReady ?: "?"}/${pulse?.modelsTotal ?: "?"}, AI keys ready = ${pulse?.keysReady ?: "?"},
                        last AI reply time = ${pulse?.lastPingMs?.let { if (it < 0) "failed" else "${it}ms" } ?: "unknown"}.
                        Weather mood: $mood $icon. End with ONE concrete suggestion for the admin.
                    """.trimIndent()
                    val ai = withTimeoutOrNull(25_000L) {
                        runCatching { SairaAiClient.complete("You are Saira, a warm Bengali assistant.", emptyList(), prompt) }.getOrNull()
                    }
                    forecast = ai?.trim().takeUnless { it.isNullOrBlank() } ?: fallback
                    loading = false
                }
            },
            enabled = !loading,
            border = BorderStroke(1.dp, CardDarkBorder)
        ) { Text(if (loading) "Saira দেখছে…" else "Saira-র পূর্বাভাস শুনুন", color = InkOnDark) }
    }
}

// ───────────────────────────── Time capsule ─────────────────────────────

/**
 * Time Capsule: write a message today, seal it, and it opens on every user's home screen at the chosen
 * moment (Eid midnight, a launch, a birthday…). Nobody — not even other admins' screens — shows it early.
 */
@Composable
internal fun TimeCapsuleCard(
    capsule: TimeCapsule,
    nowMs: Long,
    enabled: Boolean,
    onSeal: (text: String, revealAtMs: Long) -> Unit,
    onCancel: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var choice by remember { mutableIntStateOf(1) }
    val options = listOf(
        "১ ঘণ্টা পর" to { nowMs + HOUR },
        "আজ রাত ১২টা" to { nextAt(nowMs, 0, dayOffset = 1) },
        "কাল সকাল ৯টা" to { nextAt(nowMs, 9, dayOffset = 1) },
        "১ সপ্তাহ পর" to { nowMs + 7 * DAY }
    )
    DarkCard(title = "টাইম ক্যাপসুল", subtitle = "আজ লিখে সিল করুন — ঠিক সময়ে সবার স্ক্রিনে খুলে যাবে") {
        when {
            capsule.isSealed(nowMs) -> {
                Surface(shape = RoundedCornerShape(16.dp), color = SpaceDeep, border = BorderStroke(1.dp, StarToday.copy(alpha = 0.5f))) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("🔒 সিল করা · খুলবে ${countdown(capsule.revealAtMs - nowMs)} পর", color = StarToday, fontWeight = FontWeight.SemiBold)
                        Text(fmtWhen(capsule.revealAtMs), color = InkOnDarkMuted, style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(6.dp))
                        Text("“${capsule.text}”", color = InkOnDark, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedButton(onClick = onCancel, enabled = enabled, border = BorderStroke(1.dp, CardDarkBorder)) {
                    Text("ক্যাপসুল বাতিল", color = InkOnDark)
                }
            }
            capsule.isOpen(nowMs) -> {
                Text("💌 খোলা — এখন সবার হোম স্ক্রিনে দেখাচ্ছে", color = StarOnline, fontWeight = FontWeight.SemiBold)
                Text("“${capsule.text}”", color = InkOnDark, style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = onCancel, enabled = enabled, border = BorderStroke(1.dp, CardDarkBorder)) {
                    Text("সরিয়ে দিন", color = InkOnDark)
                }
            }
        }
        if (!capsule.isSealed(nowMs)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(TimeCapsule.MAX_LENGTH) },
                minLines = 2,
                placeholder = { Text("যেমন: ঈদ মোবারক! সবার জন্য ভালোবাসা ❤️") },
                modifier = Modifier.fillMaxWidth().testTag("admin_capsule_input")
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEachIndexed { i, (label, _) ->
                    FilterChip(
                        selected = choice == i,
                        onClick = { choice = i },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SpaceDeep, labelColor = InkOnDarkMuted,
                            selectedContainerColor = StarToday, selectedLabelColor = SpaceDeep
                        )
                    )
                }
            }
            val revealAt = options[choice].second()
            Text("খুলবে: ${fmtWhen(revealAt)}", color = InkOnDarkMuted, style = MaterialTheme.typography.labelSmall)
            Button(
                onClick = { onSeal(draft, revealAt); draft = "" },
                enabled = enabled && draft.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = StarToday, contentColor = SpaceDeep),
                modifier = Modifier.testTag("admin_capsule_seal")
            ) { Text("🔒 সিল করুন") }
        }
    }
}

/** The opened capsule on every user's home screen. */
@Composable
internal fun TimeCapsuleBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SpaceMid,
        modifier = Modifier.fillMaxWidth().testTag("time_capsule_banner")
    ) {
        Row(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(SpaceMid, SpaceGlow)))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("💌", fontSize = 26.sp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("টাইম ক্যাপসুল খুলেছে", color = StarToday, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(text, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ───────────────────────────── Time machine ─────────────────────────────

internal data class AdminSnapshot(
    val atMs: Long,
    val theme: String,
    val menu: String,
    val welcome: String,
    val appTitle: String,
    val announcement: String,
    val menus: List<SparkCustomMenu>
) {
    fun sameStateAs(o: AdminSnapshot) =
        theme == o.theme && menu == o.menu && welcome == o.welcome && appTitle == o.appTitle &&
            announcement == o.announcement && menus == o.menus
}

/** Remembers every look the app has had (up to 30), on this phone. */
internal class AdminTimeMachineStore(context: Context) {
    private val prefs = context.getSharedPreferences("admin_time_machine", Context.MODE_PRIVATE)

    fun load(): List<AdminSnapshot> = runCatching {
        val arr = JSONArray(prefs.getString("snapshots", "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val m = o.optJSONArray("menus") ?: JSONArray()
            AdminSnapshot(
                atMs = o.optLong("at"), theme = o.optString("theme"), menu = o.optString("menu"),
                welcome = o.optString("welcome"), appTitle = o.optString("title"), announcement = o.optString("ann"),
                menus = List(m.length()) { j ->
                    val x = m.getJSONObject(j)
                    SparkCustomMenu(x.optString("id"), x.optString("label"), x.optString("icon"), x.optString("title"), x.optString("body"))
                }
            )
        }
    }.getOrDefault(emptyList())

    /** Adds [s] when it differs from the newest snapshot; returns the updated list. */
    fun record(s: AdminSnapshot): List<AdminSnapshot> {
        val list = load()
        if (list.lastOrNull()?.sameStateAs(s) == true) return list
        val next = (list + s).takeLast(30)
        val arr = JSONArray()
        next.forEach { x ->
            arr.put(JSONObject().apply {
                put("at", x.atMs); put("theme", x.theme); put("menu", x.menu); put("welcome", x.welcome)
                put("title", x.appTitle); put("ann", x.announcement)
                put("menus", JSONArray().apply {
                    x.menus.forEach { m ->
                        put(JSONObject().apply { put("id", m.id); put("label", m.label); put("icon", m.icon); put("title", m.title); put("body", m.body) })
                    }
                })
            })
        }
        prefs.edit().putString("snapshots", arr.toString()).apply()
        return next
    }
}

private fun diffLabel(prev: AdminSnapshot?, cur: AdminSnapshot): String {
    if (prev == null) return "শুরুর অবস্থা"
    val parts = mutableListOf<String>()
    if (prev.theme != cur.theme) parts += "থিম → ${cur.theme}"
    if (prev.menu != cur.menu) parts += "মেনু → ${cur.menu}"
    if (prev.welcome != cur.welcome) parts += "ব্যানার বদল"
    if (prev.appTitle != cur.appTitle) parts += "নাম → ${cur.appTitle}"
    if (prev.announcement != cur.announcement) parts += "ঘোষণা বদল"
    val added = cur.menus.map { it.label } - prev.menus.map { it.label }.toSet()
    val removed = prev.menus.map { it.label } - cur.menus.map { it.label }.toSet()
    added.forEach { parts += "+ $it" }
    removed.forEach { parts += "− $it" }
    if (parts.isEmpty() && prev.menus != cur.menus) parts += "মেনুর লেখা বদল"
    return parts.joinToString(" · ").ifBlank { "ছোট বদল" }
}

/**
 * Time Machine: the app remembers every look it has had. Scroll the timeline and rewind the whole app
 * (theme, menu position, banner, title, announcement, custom menus) to any earlier moment in one tap.
 */
@Composable
internal fun TimeMachineCard(
    appearance: SparkAppearance,
    welcome: String,
    config: SparkDynamicConfig,
    enabled: Boolean,
    onRewind: (AdminSnapshot) -> Unit
) {
    val context = LocalContext.current
    val store = remember { AdminTimeMachineStore(context) }
    var snapshots by remember { mutableStateOf(store.load()) }
    var selected by remember { mutableStateOf<Long?>(null) }
    val current = AdminSnapshot(System.currentTimeMillis(), appearance.theme, appearance.menu, welcome, config.appTitle, config.homeAnnouncement, config.customMenus)
    // Settle first: the first values on screen are defaults until Firestore answers.
    LaunchedEffect(appearance, welcome, config) {
        delay(2_500)
        snapshots = store.record(current.copy(atMs = System.currentTimeMillis()))
    }

    DarkCard(title = "টাইম মেশিন", subtitle = "অ্যাপের প্রতিটা চেহারা মনে থাকে — যেকোনো মুহূর্তে ফিরে যান") {
        if (snapshots.isEmpty()) {
            Text("প্রথম স্মৃতি তৈরি হচ্ছে…", color = InkOnDarkMuted, style = MaterialTheme.typography.bodySmall)
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            snapshots.forEachIndexed { i, s ->
                val isNow = s.sameStateAs(current) && i == snapshots.lastIndex
                val isSel = selected == s.atMs
                if (i > 0) Box(Modifier.width(22.dp).height(2.dp).background(CardDarkBorder))
                Surface(
                    onClick = { selected = if (isSel) null else s.atMs },
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSel) StarWeek.copy(alpha = 0.25f) else SpaceDeep,
                    border = BorderStroke(1.dp, if (isNow) StarOnline else if (isSel) StarWeek else CardDarkBorder)
                ) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp).width(118.dp)) {
                        Text(if (isNow) "● এখন" else SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(s.atMs)), color = if (isNow) StarOnline else InkOnDarkMuted, fontSize = 10.sp)
                        Text(diffLabel(snapshots.getOrNull(i - 1), s), color = InkOnDark, fontSize = 12.sp, maxLines = 2)
                    }
                }
            }
        }
        val sel = snapshots.firstOrNull { it.atMs == selected }
        if (sel != null) {
            Text(
                "থিম ${sel.theme} · মেনু ${sel.menu} · ${sel.menus.size}টা কাস্টম মেনু" + if (sel.welcome.isNotBlank()) "\nব্যানার: “${sel.welcome}”" else "",
                color = InkOnDarkMuted, style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = { onRewind(sel); selected = null },
                enabled = enabled && !sel.sameStateAs(current),
                colors = ButtonDefaults.buttonColors(containerColor = StarWeek, contentColor = SpaceDeep),
                modifier = Modifier.testTag("admin_time_machine_rewind")
            ) { Text("⏪ এই মুহূর্তে ফিরে যান") }
        }
    }
}

// ───────────────────────────── shared ─────────────────────────────

@Composable
private fun DarkCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = CardDark, border = BorderStroke(1.dp, CardDarkBorder), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(title, color = InkOnDark, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = InkOnDarkMuted, style = MaterialTheme.typography.bodySmall)
            }
            content()
        }
    }
}

private fun nextAt(now: Long, hour: Int, dayOffset: Int): Long {
    val c = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, dayOffset)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return c.timeInMillis
}

private fun fmtWhen(ms: Long): String = SimpleDateFormat("EEE, d MMM · h:mm a", Locale.getDefault()).format(Date(ms))

private fun countdown(ms: Long): String {
    val m = (ms / 60_000L).coerceAtLeast(0)
    return when {
        m < 60 -> "${m} মিনিট"
        m < 24 * 60 -> "${m / 60} ঘণ্টা ${m % 60} মিনিট"
        else -> "${m / (24 * 60)} দিন ${(m % (24 * 60)) / 60} ঘণ্টা"
    }
}

/** The whole Cosmos tab of the admin panel. */
@Composable
internal fun AdminCosmosTab(
    currentUserId: String,
    adminName: String,
    isOnline: Boolean,
    busy: Boolean,
    appearance: SparkAppearance,
    welcomeBanner: String,
    dynamicConfig: SparkDynamicConfig,
    sparkAdminRepo: SparkAdminRepository,
    profiles: List<UserProfile>,
    adminWrite: suspend (suspend () -> Result<Unit>) -> Result<Unit>,
    onBusy: (Boolean) -> Unit,
    onFeedback: (String, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val capsule by remember { sparkAdminRepo.observeTimeCapsule() }.collectAsStateCompat(TimeCapsule())
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    var pulse by remember { mutableStateOf<AiPulse?>(null) }

    fun write(okMsg: String, block: suspend () -> Result<Unit>) {
        scope.launch {
            onBusy(true)
            adminWrite(block)
                .onSuccess { onFeedback(okMsg, false) }
                .onFailure { onFeedback(friendlyFirestoreMessage(it), true) }
            onBusy(false)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CosmosHero(profiles = profiles, nowMs = nowMs, adminName = adminName)
        AiHeartbeatCard(onPulse = { pulse = it })
        AppWeatherCard(profiles = profiles, nowMs = nowMs, pulse = pulse)
        TimeCapsuleCard(
            capsule = capsule,
            nowMs = nowMs,
            enabled = isOnline && !busy,
            onSeal = { text, at -> write("টাইম ক্যাপসুল সিল হয়েছে 🔒 — ${fmtWhen(at)}-এ খুলবে") { sparkAdminRepo.saveTimeCapsule(currentUserId, text, at) } },
            onCancel = { write("টাইম ক্যাপসুল সরানো হয়েছে") { sparkAdminRepo.saveTimeCapsule(currentUserId, "", System.currentTimeMillis()) } }
        )
        TimeMachineCard(
            appearance = appearance,
            welcome = welcomeBanner,
            config = dynamicConfig,
            enabled = isOnline && !busy,
            onRewind = { s ->
                write("⏪ অ্যাপ ফিরে গেছে ${SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(s.atMs))}-এর চেহারায়") {
                    runCatching {
                        if (s.theme.isNotBlank()) sparkAdminRepo.applySparkProposal(currentUserId, SparkCommandProposal.SetTheme(s.theme)).getOrThrow()
                        if (s.menu.isNotBlank()) sparkAdminRepo.applySparkProposal(currentUserId, SparkCommandProposal.SetMenu(s.menu)).getOrThrow()
                        if (s.welcome.isNotBlank()) sparkAdminRepo.applySparkProposal(currentUserId, SparkCommandProposal.SetWelcome(s.welcome)).getOrThrow()
                        sparkAdminRepo.saveSparkDynamicConfig(
                            currentUserId,
                            SparkDynamicConfig(appTitle = s.appTitle.ifBlank { "Chatbox" }, homeAnnouncement = s.announcement, customMenus = s.menus)
                        ).getOrThrow()
                    }
                }
            }
        )
    }
}

@Composable
private fun <T> kotlinx.coroutines.flow.Flow<T>.collectAsStateCompat(initial: T) =
    androidx.compose.runtime.produceState(initial, this) { collect { value = it } }


/**
 * Always-visible user numbers at the top of the admin panel: total users, active right now,
 * offline, today and this week. Live (updates the moment someone opens / closes Chatbox).
 */
@Composable
internal fun AdminUserStatsBar(profiles: Result<List<UserProfile>>?, onRetry: () -> Unit) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = SpaceDeep,
        border = BorderStroke(1.dp, CardDarkBorder),
        modifier = Modifier.fillMaxWidth().testTag("admin_user_stats")
    ) {
        Column(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(SpaceMid, SpaceDeep)))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val list = profiles?.getOrNull()
            when {
                profiles == null -> Text("ইউজারের হিসাব আনা হচ্ছে…", color = InkOnDarkMuted, style = MaterialTheme.typography.bodySmall)
                list == null -> {
                    Text(
                        "ইউজারের হিসাব দেখা যাচ্ছে না — উপরের Verify চেপে অ্যাডমিন যাচাই করুন।",
                        color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = onRetry, border = BorderStroke(1.dp, CardDarkBorder)) {
                        Text("আবার চেষ্টা করুন", color = InkOnDark)
                    }
                }
                else -> {
                    val total = list.size
                    val online = list.count { ringOf(it, nowMs) == 0 }
                    val today = list.count { ringOf(it, nowMs) <= 1 }
                    val week = list.count { ringOf(it, nowMs) <= 2 }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("👥 ইউজার পরিসংখ্যান", color = InkOnDark, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Box(Modifier.size(8.dp).background(StarOnline, CircleShape))
                        Spacer(Modifier.width(5.dp))
                        Text("লাইভ", color = StarOnline, fontSize = 11.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("মোট ইউজার", total, InkOnDark, Modifier.weight(1f), "stat_total")
                        StatTile("এখন অ্যাক্টিভ", online, StarOnline, Modifier.weight(1f), "stat_online")
                        StatTile("অফলাইন", total - online, StarDormant, Modifier.weight(1f), "stat_offline")
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("আজ অ্যাক্টিভ", today, StarToday, Modifier.weight(1f), "stat_today")
                        StatTile("৭ দিনে অ্যাক্টিভ", week, StarWeek, Modifier.weight(1f), "stat_week")
                        StatTile("নতুন ভার্সনে", list.count { it.lastActiveAtMs > 0L }, Color(0xFF67E8F9), Modifier.weight(1f), "stat_updated")
                    }
                    val unknown = list.count { it.lastActiveAtMs <= 0L }
                    if (unknown > 0) {
                        Text(
                            "$unknown জন এখনো পুরনো ভার্সনে — আপডেট না করা পর্যন্ত তাদের অ্যাক্টিভ/অফলাইন জানা যাবে না।",
                            color = InkOnDarkMuted, style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: Int, color: Color, modifier: Modifier, tag: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier.then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier)
    ) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$value", color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(label, color = InkOnDarkMuted, fontSize = 11.sp, maxLines = 1)
        }
    }
}
