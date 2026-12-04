package com.example.chatbox.admin

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.annotation.DrawableRes
import java.util.*
import kotlin.math.abs
import kotlin.math.sin

data class DrawableCharItem(
    val name: String,
    @DrawableRes val drawableRes: Int,
    val mouthOffsetYRatio: Float = -0.14f // ছবির কেন্দ্র থেকে মুখের আনুমানিক অবস্থান
)

data class DrawableClothFilter(
    val label: String,
    val tintColor: Int?, // null হলে আসল রঙ থাকবে
    val showBag: Boolean = false
)

class DrawableAvatarActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var boardView: DrawableSpriteStageView
    private lateinit var drawerScroll: HorizontalScrollView
    private lateinit var drawerRow: LinearLayout
    private lateinit var statusTv: TextView
    private lateinit var etText: EditText

    private var tts: TextToSpeech? = null
    private var voicePitch = 1.0f
    private var voiceRate = 0.96f
    private var currentMenuType = ""

    // res/drawable-এ রাখা ছবিগুলোর তালিকা
    // আপনার drawable ফাইলের নাম অনুযায়ী R.drawable.xxx ঠিক করে নেবেন
    private val drawableCharacters = listOf(
        DrawableCharItem("গ্লাস বয়", android.R.drawable.sym_def_app_icon, -0.14f),
        DrawableCharItem("কার্লি গার্ল", android.R.drawable.sym_def_app_icon, -0.14f),
        DrawableCharItem("রেড ভেস্ট", android.R.drawable.sym_def_app_icon, -0.14f),
        DrawableCharItem("স্মার্ট বয়", android.R.drawable.sym_def_app_icon, -0.14f),
        DrawableCharItem("হুডি গার্ল", android.R.drawable.sym_def_app_icon, -0.14f),
        DrawableCharItem("দাড়িওয়ালা", android.R.drawable.sym_def_app_icon, -0.14f),
        DrawableCharItem("অফিস টাই", android.R.drawable.sym_def_app_icon, -0.14f)
    )

    private val clothOptions = listOf(
        DrawableClothFilter("আসল ড্রেস", null, showBag = false),
        DrawableClothFilter("ব্যাগসহ ড্রেস", null, showBag = true),
        DrawableClothFilter("ওয়ার্ম টোন", Color.parseColor("#22FF9800"), showBag = false),
        DrawableClothFilter("কুল টোন", Color.parseColor("#222196F3"), showBag = false),
        DrawableClothFilter("ভিন্টেজ টোন", Color.parseColor("#28795548"), showBag = true)
    )

    private val voices = listOf(
        "Neutral" to (1.00f to 0.96f),
        "Boy" to (1.15f to 1.00f),
        "Girl" to (1.30f to 1.02f),
        "দাদু" to (0.72f to 0.84f),
        "Cartoon" to (1.42f to 1.10f)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111115"))
            setPadding(16, 80, 16, 16)
        }

        // ১. মেনু বার (Character Bar | Voice Bar | Cloths Bar)
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        topBar.addView(makeBarBtn("👤 Character Bar") { openDrawer("CHAR") })
        topBar.addView(makeBarBtn("🎙️ Voice Bar") { openDrawer("VOICE") })
        topBar.addView(makeBarBtn("👕 Cloths Bar") { openDrawer("CLOTH") })
        root.addView(topBar)

        // ২. সিলেক্ট করা মেনুর অপশন ড্রয়ার
        drawerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, 8, 0, 6)
        }
        drawerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        drawerScroll.addView(drawerRow)
        root.addView(drawerScroll)

        // ৩. স্ট্যাটাস বার
        statusTv = TextView(this).apply {
            text = "Character Bar চাপুন → ক্যারেক্টার সিলেক্ট করুন → লিখে 'বলো' চাপুন"
            setTextColor(Color.parseColor("#80CBC4"))
            textSize = 11f
            setBackgroundColor(Color.parseColor("#1C1C24"))
            setPadding(12, 8, 12, 8)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 8) }
            layoutParams = lp
        }
        root.addView(statusTv)

        // ৪. Main Editing Board
        boardView = DrawableSpriteStageView(this).apply {
            setCharacterFromDrawable(drawableCharacters[0])
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(boardView)

        // ৫. স্ক্রিপ্ট ইনপুট ও বলো বাটন
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 8, 0, 6)
        }
        etText = EditText(this).apply {
            hint = "যেমন: সজীব ব্যাগ নিয়ে হাঁটছে"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 13f
            setBackgroundColor(Color.parseColor("#202029"))
            setPadding(14, 12, 14, 12)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSpeak = Button(this).apply {
            text = "▶️ বলো"
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { speakAndAnimateDrawable() }
        }
        inputRow.addView(etText)
        inputRow.addView(btnSpeak)
        root.addView(inputRow)

        // ৬. ডাউনলোড বাটন
        val btnDownload = Button(this).apply {
            text = "⬇️ ডাউনলোড (গ্যালারিতে সেভ)"
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            setOnClickListener { saveBoardToGallery() }
        }
        root.addView(btnDownload)

        setContentView(root)
    }

    private fun makeBarBtn(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 11f
        minHeight = 0
        minimumHeight = 0
        setPadding(10, 10, 10, 10)
        setBackgroundColor(Color.parseColor("#262632"))
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { setMargins(3, 0, 3, 0) }
        setOnClickListener { onClick() }
    }

    private fun openDrawer(type: String) {
        if (currentMenuType == type && drawerScroll.visibility == View.VISIBLE) {
            drawerScroll.visibility = View.GONE
            currentMenuType = ""
            return
        }
        currentMenuType = type
        drawerRow.removeAllViews()
        drawerScroll.visibility = View.VISIBLE

        when (type) {
            "CHAR" -> {
                drawableCharacters.forEach { item ->
                    drawerRow.addView(makeChip(item.name) {
                        boardView.setCharacterFromDrawable(item)
                        statusTv.text = "Character: ${item.name}"
                    })
                }
            }
            "VOICE" -> {
                voices.forEach { (vName, pr) ->
                    drawerRow.addView(makeChip(vName) {
                        voicePitch = pr.first
                        voiceRate = pr.second
                        tts?.setPitch(voicePitch)
                        tts?.setSpeechRate(voiceRate)
                        statusTv.text = "Voice: $vName"
                    })
                }
            }
            "CLOTH" -> {
                clothOptions.forEach { cItem ->
                    drawerRow.addView(makeChip(cItem.label) {
                        boardView.setClothFilter(cItem)
                        statusTv.text = "Cloth: ${cItem.label}"
                    })
                }
            }
        }
    }

    private fun makeChip(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        textSize = 11f
        minHeight = 0
        minimumHeight = 0
        setPadding(16, 8, 16, 8)
        setBackgroundColor(Color.parseColor("#323244"))
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 8, 0) }
        setOnClickListener { onClick() }
    }

    private fun speakAndAnimateDrawable() {
        val raw = etText.text.toString().trim()
        val msg = if (raw.isEmpty()) "কিরে জহির কি খবর?" else raw

        val hasBag = msg.contains("ব্যাগ") || msg.contains("bag", ignoreCase = true)
        val isWalking = msg.contains("হাঁট") || msg.contains("চল") || hasBag

        val durationMs = (msg.length * 90L / voiceRate).toLong().coerceIn(1800L, 12000L)
        boardView.startAction(durationMs = durationMs, walk = isWalking, bag = hasBag)

        tts?.setPitch(voicePitch)
        tts?.setSpeechRate(voiceRate)
        tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "DRAWABLE_TTS")
        statusTv.text = "🗣️ কথা বলছে..."
    }

    private fun saveBoardToGallery() {
        val w = boardView.width
        val h = boardView.height
        if (w <= 0 || h <= 0) return

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        boardView.draw(Canvas(bmp))

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Drawable_Avatar_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AvatarStudio")
            }
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            contentResolver.openOutputStream(it)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bmp.recycle()
            Toast.makeText(this, "গ্যালারিতে সেভ হয়েছে!", Toast.LENGTH_LONG).show()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("bn", "BD"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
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

class DrawableSpriteStageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var charBitmap: Bitmap? = null
    private var mouthOffsetYRatio = -0.14f
    private var clothFilter = DrawableClothFilter("আসল ড্রেস", null, false)

    private var activeUntil = 0L
    private var isWalking = false
    private var hasBag = false
    private var tick = 0f

    private val mouthFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val mouthStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = 4f
    }
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)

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

    fun setCharacterFromDrawable(item: DrawableCharItem) {
        mouthOffsetYRatio = item.mouthOffsetYRatio
        charBitmap = BitmapFactory.decodeResource(resources, item.drawableRes)
        invalidate()
    }

    fun setClothFilter(filter: DrawableClothFilter) {
        clothFilter = filter
        tintPaint.colorFilter = filter.tintColor?.let {
            PorterDuffColorFilter(it, PorterDuff.Mode.SRC_ATOP)
        }
        invalidate()
    }

    fun startAction(durationMs: Long, walk: Boolean, bag: Boolean) {
        activeUntil = System.currentTimeMillis() + durationMs
        isWalking = walk
        hasBag = bag
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.parseColor("#FFFFFF"))

        val bmp = charBitmap ?: return
        val active = System.currentTimeMillis() < activeUntil

        val bounceY = if (active) abs(sin(tick * 1.6f)) * (if (isWalking) 18f else 8f) else 0f
        val tiltDeg = if (active) sin(tick * 1.2f) * 3.5f else 0f
        val walkShiftX = if (active && isWalking) sin(tick * 1.3f) * 24f else 0f
        val mouthOpen = if (active) abs(sin(tick * 2.1f)) * 18f else 0f

        val cx = width / 2f + walkShiftX
        val cy = height / 2f - bounceY

        val maxW = width * 0.68f
        val maxH = height * 0.72f
        val scale = minOf(maxW / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1))
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale

        canvas.save()
        canvas.rotate(tiltDeg, cx, cy)

        val destRect = RectF(cx - drawW / 2f, cy - drawH / 2f, cx + drawW / 2f, cy + drawH / 2f)
        canvas.drawBitmap(bmp, null, destRect, if (clothFilter.tintColor != null) tintPaint else null)

        // ছবির মুখের জায়গায় ডাইনামিক লিপ-সিং মুখ ওভারলে
        val mouthCenterY = cy + (drawH * mouthOffsetYRatio)
        val mouthH = (5f + mouthOpen).coerceAtLeast(5f)
        val mouthW = 16f + (mouthOpen * 0.35f)
        val mouthRect = RectF(cx - mouthW, mouthCenterY - mouthH / 2f, cx + mouthW, mouthCenterY + mouthH / 2f)

        if (active) {
            mouthFill.color = Color.parseColor("#7A1C2C")
            canvas.drawOval(mouthRect, mouthFill)
            canvas.drawOval(mouthRect, mouthStroke)
        }

        // প্রম্পটে বা Cloths মেনুতে ব্যাগ থাকলে হাতে ব্যাগ ওভারলে
        if (hasBag || clothFilter.showBag) {
            val bagX = cx + (drawW * 0.34f)
            val bagY = cy + (drawH * 0.08f) - (mouthOpen * 0.4f)
            mouthFill.color = Color.parseColor("#8D6E63")
            val bagRect = RectF(bagX - 24f, bagY, bagX + 24f, bagY + 52f)
            canvas.drawRoundRect(bagRect, 10f, 10f, mouthFill)
            canvas.drawRoundRect(bagRect, 10f, 10f, mouthStroke)
        }

        canvas.restore()
    }
}
