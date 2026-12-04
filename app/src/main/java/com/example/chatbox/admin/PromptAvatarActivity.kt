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

class PromptAvatarActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private lateinit var stage: PromptStageView
    private lateinit var etPrompt: EditText
    private lateinit var tvStatus: TextView

    private var voicePitch = 1.0f
    private var voiceRate = 0.95f

    // ১. ভয়েস মেনু বারের অপশন
    private val voiceMenu = listOf(
        "Neutral" to (1.00f to 0.95f),
        "Boy" to (1.15f to 1.00f),
        "Girl" to (1.30f to 1.02f),
        "দাদু" to (0.72f to 0.84f),
        "Cartoon" to (1.42f to 1.10f)
    )

    // ২. ক্যারেক্টার মেনু বারের অপশন (ত্বকের রঙ ও চুলের ধরন)
    private val characterMenu = listOf(
        "সজীব" to (Color.parseColor("#F5CBA7") to 0),
        "জহির" to (Color.parseColor("#E0AC69") to 1),
        "সায়রা" to (Color.parseColor("#FAD7A0") to 2),
        "দাদুভাই" to (Color.parseColor("#EDBB99") to 0),
        "রোবট" to (Color.parseColor("#B0BEC5") to 1)
    )

    // ৩. ড্রেস মেনু বারের অপশন (শার্ট ও প্যান্টের রঙ)
    private val dressMenu = listOf(
        "লাল-নীল" to (Color.parseColor("#E53935") to Color.parseColor("#1E88E5")),
        "সবুজ-কালো" to (Color.parseColor("#43A047") to Color.parseColor("#212121")),
        "হলুদ-মেরুন" to (Color.parseColor("#FDD835") to Color.parseColor("#8E0000")),
        "সাদা-নেভি" to (Color.WHITE to Color.parseColor("#0D47A1")),
        "বেগুনি-ধূসর" to (Color.parseColor("#8E24AA") to Color.parseColor("#455A64"))
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121216"))
            setPadding(16, 84, 16, 20)
        }

        tvStatus = TextView(this).apply {
            text = "মেনু থেকে Voice, Character, Dress নিন এবং প্রম্পট লিখুন"
            setTextColor(Color.parseColor("#81C784"))
            textSize = 12f
            setPadding(0, 0, 0, 6)
        }
        root.addView(tvStatus)

        // মেনু বার ১: Voice Menu Bar
        root.addView(makeMenuLabel("🎙️ Voice Menu:"))
        root.addView(makeHorizontalBar { bar ->
            voiceMenu.forEach { (label, cfg) ->
                bar.addView(makeChipButton(label) {
                    voicePitch = cfg.first
                    voiceRate = cfg.second
                    tts?.setPitch(voicePitch)
                    tts?.setSpeechRate(voiceRate)
                    tvStatus.text = "Voice সিলেক্ট: $label"
                })
            }
        })

        // মেনু বার ২: Character Menu Bar
        root.addView(makeMenuLabel("🧑 Character Menu:"))
        root.addView(makeHorizontalBar { bar ->
            characterMenu.forEach { (name, cfg) ->
                bar.addView(makeChipButton(name) {
                    stage.setCharacter(name, cfg.first, cfg.second)
                    tvStatus.text = "Character সিলেক্ট: $name"
                })
            }
        })

        // মেনু বার ৩: Dress Menu Bar
        root.addView(makeMenuLabel("👕 Dress Menu:"))
        root.addView(makeHorizontalBar { bar ->
            dressMenu.forEach { (dressName, cfg) ->
                bar.addView(makeChipButton(dressName) {
                    stage.setDress(cfg.first, cfg.second)
                    tvStatus.text = "Dress সিলেক্ট: $dressName"
                })
            }
        })

        // অ্যানিমেশন স্টেজ
        stage = PromptStageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { setMargins(0, 10, 0, 10) }
        }
        root.addView(stage)

        // প্রম্পট ইনপুট (যেমন: "সজীব ব্যাগ নিয়ে হাঁটছে")
        etPrompt = EditText(this).apply {
            hint = "যেমন: সজীব ব্যাগ নিয়ে হাঁটছে"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#22222B"))
            setPadding(16, 14, 16, 14)
        }
        root.addView(etPrompt)

        val btnRun = Button(this).apply {
            text = "▶️ চালাও (Prompt Action + Voice)"
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 0) }
            layoutParams = lp
            setOnClickListener { runPromptAction() }
        }
        root.addView(btnRun)

        setContentView(root)
    }

    private fun runPromptAction() {
        val rawPrompt = etPrompt.text.toString().trim()
        val prompt = if (rawPrompt.isEmpty()) "সজীব ব্যাগ নিয়ে হাঁটছে" else rawPrompt

        // প্রম্পটে ক্যারেক্টারের নাম থাকলে অটো সিলেক্ট করা
        characterMenu.firstOrNull { (name, _) -> prompt.contains(name) }?.let { (name, cfg) ->
            stage.setCharacter(name, cfg.first, cfg.second)
        }

        // প্রম্পটে "ব্যাগ" থাকলে হাতে ব্যাগ দেওয়া এবং "হাঁট" থাকলে হাঁটার অ্যানিমেশন চালু করা
        val hasBag = prompt.contains("ব্যাগ") || prompt.contains("bag", ignoreCase = true)
        val isWalking = prompt.contains("হাঁট") || prompt.contains("চল") || prompt.contains("walk", ignoreCase = true) || hasBag

        val durationMs = (prompt.length * 95L).coerceIn(2200L, 12000L)
        stage.applyPromptAction(hasBag = hasBag, isWalking = isWalking, durationMs = durationMs)

        tvStatus.text = "অ্যাকশন: ${if (hasBag) "হাতে ব্যাগ " else ""}${if (isWalking) "+ হাঁটছে" else "+ কথা বলছে"}"

        tts?.setPitch(voicePitch)
        tts?.setSpeechRate(voiceRate)
        tts?.speak(prompt, TextToSpeech.QUEUE_FLUSH, null, "PROMPT_RUN")
    }

    private fun makeMenuLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#B0BEC5"))
        textSize = 11f
        setPadding(0, 4, 0, 2)
    }

    private fun makeHorizontalBar(build: (LinearLayout) -> Unit): HorizontalScrollView {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        build(row)
        scroll.addView(row)
        return scroll
    }

    private fun makeChipButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 11f
        minHeight = 0
        minimumHeight = 0
        setPadding(18, 6, 18, 6)
        setBackgroundColor(Color.parseColor("#2A2A36"))
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 8, 0) }
        setOnClickListener { onClick() }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val lang = tts?.setLanguage(Locale("bn", "BD"))
            if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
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

class PromptStageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var charName = "সজীব"
    private var skinColor = Color.parseColor("#F5CBA7")
    private var hairType = 0
    private var shirtColor = Color.parseColor("#E53935")
    private var pantsColor = Color.parseColor("#1E88E5")

    private var hasBag = false
    private var isWalking = false
    private var activeUntil = 0L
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
                tick += 0.22f
                if (System.currentTimeMillis() > activeUntil) {
                    isWalking = false
                }
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setCharacter(name: String, skin: Int, hair: Int) {
        charName = name
        skinColor = skin
        hairType = hair
        invalidate()
    }

    fun setDress(shirt: Int, pants: Int) {
        shirtColor = shirt
        pantsColor = pants
        invalidate()
    }

    fun applyPromptAction(hasBag: Boolean, isWalking: Boolean, durationMs: Long) {
        this.hasBag = hasBag
        this.isWalking = isWalking
        this.activeUntil = System.currentTimeMillis() + durationMs
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val active = System.currentTimeMillis() < activeUntil
        val walkSwing = if (active && isWalking) sin(tick * 1.4f) * 28f else 0f
        val talkOpen = if (active) abs(sin(tick * 1.8f)) * 22f else 0f
        val bounce = if (active && isWalking) abs(sin(tick * 1.4f)) * 10f else 0f

        val cx = width / 2f
        val cy = height * 0.56f - bounce

        // পা ও জুতা (হাঁটার সময় পা সামনে-পিছনে নড়বে)
        fill.color = pantsColor
        canvas.drawLine(cx - 26f, cy + 65f, cx - 26f + walkSwing, cy + 145f, stroke.apply {
            color = pantsColor; strokeWidth = 22f
        })
        canvas.drawLine(cx + 26f, cy + 65f, cx + 26f - walkSwing, cy + 145f, stroke.apply {
            color = pantsColor; strokeWidth = 22f
        })

        fill.color = Color.parseColor("#5D4037")
        canvas.drawRoundRect(RectF(cx - 52f + walkSwing, cy + 135f, cx + walkSwing, cy + 160f), 12f, 12f, fill)
        canvas.drawRoundRect(RectF(cx - walkSwing, cy + 135f, cx + 52f - walkSwing, cy + 160f), 12f, 12f, fill)

        // বাম হাত ও ডান হাত
        val rightHandX = cx + 82f
        val rightHandY = cy + 35f - (if (active) abs(sin(tick)) * 15f else 0f)

        stroke.color = skinColor
        stroke.strokeWidth = 16f
        canvas.drawLine(cx - 52f, cy - 18f, cx - 82f, cy + 35f - walkSwing * 0.4f, stroke)
        canvas.drawLine(cx + 52f, cy - 18f, rightHandX, rightHandY, stroke)

        fill.color = Color.WHITE
        canvas.drawCircle(cx - 82f, cy + 35f - walkSwing * 0.4f, 14f, fill)
        canvas.drawCircle(rightHandX, rightHandY, 14f, fill)

        // প্রম্পটে "ব্যাগ" থাকলে ডান হাতে ব্যাগ আসবে
        if (hasBag) {
            fill.color = Color.parseColor("#8D6E63")
            stroke.color = Color.BLACK
            stroke.strokeWidth = 5f
            val bagRect = RectF(rightHandX - 24f, rightHandY + 12f, rightHandX + 24f, rightHandY + 62f)
            canvas.drawRoundRect(bagRect, 10f, 10f, fill)
            canvas.drawRoundRect(bagRect, 10f, 10f, stroke)
            // ব্যাগের হাতল
            canvas.drawArc(RectF(rightHandX - 12f, rightHandY - 2f, rightHandX + 12f, rightHandY + 20f), 180f, 180f, false, stroke)
        }

        // শার্ট / ড্রেস
        fill.color = shirtColor
        canvas.drawRoundRect(RectF(cx - 52f, cy - 30f, cx + 52f, cy + 72f), 18f, 18f, fill)

        // মাথা ও চুল
        val headY = cy - 95f
        fill.color = skinColor
        canvas.drawCircle(cx, headY, 56f, fill)

        stroke.color = Color.BLACK
        stroke.strokeWidth = 5f
        if (hairType == 0) {
            for (i in -3..3) canvas.drawLine(cx + i * 13f, headY - 52f, cx + i * 15f, headY - 72f, stroke)
        } else if (hairType == 1) {
            fill.color = Color.parseColor("#212121")
            canvas.drawArc(RectF(cx - 56f, headY - 58f, cx + 56f, headY - 6f), 180f, 180f, true, fill)
        } else {
            fill.color = Color.parseColor("#4E342E")
            canvas.drawArc(RectF(cx - 58f, headY - 58f, cx + 58f, headY + 15f), 175f, 190f, true, fill)
        }

        // চোখ ও লিপ-সিং মুখ
        fill.color = Color.WHITE
        canvas.drawCircle(cx - 18f, headY - 8f, 12f, fill)
        canvas.drawCircle(cx + 18f, headY - 8f, 12f, fill)
        fill.color = Color.BLACK
        canvas.drawCircle(cx - 16f, headY - 8f, 5f, fill)
        canvas.drawCircle(cx + 20f, headY - 8f, 5f, fill)

        val mH = (6f + talkOpen).coerceAtLeast(6f)
        fill.color = Color.parseColor("#880E4F")
        canvas.drawOval(RectF(cx - 18f, headY + 20f - mH / 2f, cx + 18f, headY + 20f + mH / 2f), fill)
    }
}
