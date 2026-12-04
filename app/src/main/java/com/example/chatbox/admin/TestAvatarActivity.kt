package com.example.chatbox.admin

import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.util.AttributeSet
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import java.util.*
import kotlin.math.abs
import kotlin.math.sin

class TestAvatarActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private lateinit var stage: SimpleCartoonView
    private lateinit var etInput: EditText
    private lateinit var tvInfo: TextView

    private val charColors = listOf(
        "জহির" to (Color.parseColor("#E53935") to Color.parseColor("#283593")),
        "সায়রা" to (Color.parseColor("#D81B60") to Color.parseColor("#4A148C")),
        "দাদু" to (Color.parseColor("#ECEFF1") to Color.parseColor("#455A64")),
        "পুলিশ" to (Color.parseColor("#154360") to Color.parseColor("#0B2545")),
        "রোবট" to (Color.parseColor("#37474F") to Color.parseColor("#263238"))
    )

    private val voicePresets = listOf(
        "Neutral" to (1.0f to 0.95f),
        "Boy" to (1.15f to 1.0f),
        "Girl" to (1.30f to 1.02f),
        "দাদু" to (0.72f to 0.85f),
        "Cartoon" to (1.42f to 1.10f)
    )

    private var selectedPitch = 1.0f
    private var selectedRate = 0.95f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(20, 90, 20, 24)
        }

        // ক্যারেক্টার মেনু
        val charBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        charColors.forEach { (name, colors) ->
            val btn = Button(this).apply {
                text = name
                textSize = 11f
                setBackgroundColor(Color.parseColor("#2A2A2A"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(2, 0, 2, 0) }
                setOnClickListener {
                    stage.setColors(colors.first, colors.second)
                    tvInfo.text = "ক্যারেক্টার: $name"
                }
            }
            charBar.addView(btn)
        }
        root.addView(charBar)

        // ভয়েস প্রিসেট মেনু
        val voiceBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 8, 0, 8)
        }
        voicePresets.forEach { (vName, pr) ->
            val btn = Button(this).apply {
                text = vName
                textSize = 11f
                setBackgroundColor(Color.parseColor("#263238"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(2, 0, 2, 0) }
                setOnClickListener {
                    selectedPitch = pr.first
                    selectedRate = pr.second
                    tts?.setPitch(selectedPitch)
                    tts?.setSpeechRate(selectedRate)
                    tvInfo.text = "ভয়েস: $vName"
                }
            }
            voiceBar.addView(btn)
        }
        root.addView(voiceBar)

        tvInfo = TextView(this).apply {
            text = "লিখে 'বলো' চাপুন"
            setTextColor(Color.GREEN)
            setPadding(0, 4, 0, 8)
        }
        root.addView(tvInfo)

        // কার্টুন ক্যানভাস
        stage = SimpleCartoonView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(stage)

        // টেক্সট ও বাটন
        etInput = EditText(this).apply {
            hint = "কিরে জহির কি খবর?"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#222222"))
            setPadding(16, 14, 16, 14)
        }
        root.addView(etInput)

        val btnSpeak = Button(this).apply {
            text = "▶️ বলো ও অ্যানিমেট করো"
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val msg = etInput.text.toString().trim().ifEmpty { "কিরে জহির কি খবর?" }
                tts?.setPitch(selectedPitch)
                tts?.setSpeechRate(selectedRate)
                tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "TEST_ID")
                stage.startTalking(msg.length * 90L)
            }
        }
        root.addView(btnSpeak)

        setContentView(root)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val r = tts?.setLanguage(Locale("bn", "BD"))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.US
            }
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

class SimpleCartoonView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var shirtColor = Color.parseColor("#E53935")
    private var pantsColor = Color.parseColor("#283593")
    private var talkingUntil = 0L
    private var tick = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }

    init {
        post(object : Runnable {
            override fun run() {
                tick += 0.25f
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setColors(shirt: Int, pants: Int) {
        shirtColor = shirt
        pantsColor = pants
        invalidate()
    }

    fun startTalking(durationMs: Long) {
        talkingUntil = System.currentTimeMillis() + durationMs.coerceAtLeast(1200L)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val isTalking = System.currentTimeMillis() < talkingUntil
        val talkWave = if (isTalking) abs(sin(tick)) else 0f

        val cx = width / 2f
        val cy = height / 2f

        // পা ও জুতা
        fill.color = pantsColor
        canvas.drawRect(cx - 45f, cy + 70f, cx - 15f, cy + 160f, fill)
        canvas.drawRect(cx + 15f, cy + 70f, cx + 45f, cy + 160f, fill)
        fill.color = Color.parseColor("#6D4C41")
        canvas.drawRoundRect(RectF(cx - 65f, cy + 150f, cx - 10f, cy + 180f), 14f, 14f, fill)
        canvas.drawRoundRect(RectF(cx + 10f, cy + 150f, cx + 65f, cy + 180f), 14f, 14f, fill)

        // হাত ও গ্লাভস (কথা বললে ওপর-নিচে নড়বে)
        val armLift = talkWave * 55f
        stroke.color = Color.parseColor("#F5CBA7")
        stroke.strokeWidth = 16f
        canvas.drawLine(cx - 55f, cy - 20f, cx - 95f, cy + 45f - armLift, stroke)
        canvas.drawLine(cx + 55f, cy - 20f, cx + 95f, cy + 45f - armLift, stroke)

        fill.color = Color.WHITE
        canvas.drawCircle(cx - 95f, cy + 45f - armLift, 16f, fill)
        canvas.drawCircle(cx + 95f, cy + 45f - armLift, 16f, fill)

        // শরীর
        fill.color = shirtColor
        canvas.drawRoundRect(RectF(cx - 55f, cy - 35f, cx + 55f, cy + 80f), 20f, 20f, fill)

        // মাথা
        val headY = cy - 105f - (talkWave * 8f)
        fill.color = Color.parseColor("#F5CBA7")
        canvas.drawCircle(cx, headY, 62f, fill)

        // চোখ
        fill.color = Color.WHITE
        canvas.drawCircle(cx - 20f, headY - 10f, 13f, fill)
        canvas.drawCircle(cx + 20f, headY - 10f, 13f, fill)
        fill.color = Color.BLACK
        canvas.drawCircle(cx - 18f, headY - 10f, 5f, fill)
        canvas.drawCircle(cx + 22f, headY - 10f, 5f, fill)

        // মুখ / লিপ-সিং
        val mouthH = 6f + (talkWave * 28f)
        fill.color = Color.parseColor("#880E4F")
        canvas.drawOval(RectF(cx - 20f, headY + 22f - mouthH / 2f, cx + 20f, headY + 22f + mouthH / 2f), fill)
    }
}
