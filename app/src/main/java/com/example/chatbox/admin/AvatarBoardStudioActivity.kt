package com.example.chatbox.admin

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.util.*
import kotlin.math.abs
import kotlin.math.sin

// ক্যারেক্টার প্রোফাইল (আপনার পাঠানো ছবিগুলোর স্টাইলে)
data class StudioChar(
    val id: String,
    val title: String,
    val isFemale: Boolean,
    val hasGlasses: Boolean,
    val hasBeard: Boolean,
    val skinColor: Int,
    val hairColor: Int,
    val defaultShirt: Int,
    val defaultPants: Int
)

// পোশাক / ড্রেস প্রিসেট (Cloths Bar)
data class ClothOutfit(
    val name: String,
    val topColor: Int,
    val bottomColor: Int,
    val hasTieOrVest: Boolean = false
)

// ভয়েস প্রিসেট (Voice Bar)
data class StudioVoice(
    val name: String,
    val pitch: Float,
    val rate: Float
)

enum class ActiveTab { CHARACTER, VOICE, CLOTHS }

class AvatarBoardStudioActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var editingBoard: EditingBoardView
    private lateinit var statusBarText: TextView
    private lateinit var subDrawerContainer: HorizontalScrollView
    private lateinit var subDrawerRow: LinearLayout
    private lateinit var etScript: EditText
    private lateinit var btnMicRecord: Button
    private lateinit var btnSpeak: Button
    private lateinit var btnDownload: Button

    private var tts: TextToSpeech? = null
    private var activeTab: ActiveTab? = null

    private var isRecordingVoice = false
    private var audioRecorder: MediaRecorder? = null
    private var ampReader: AudioRecord? = null
    private var recordedVoiceFile: File? = null

    private var currentVoice = StudioVoice("Neutral", 1.0f, 0.96f)
    private var currentCloth = ClothOutfit("ক্লাসিক শার্ট-প্যান্ট", Color.parseColor("#ECEFF1"), Color.parseColor("#263238"))

    // আপনার পাঠানো ছবিগুলোর স্টাইল অনুযায়ী ক্যারেক্টার লিস্ট
    private val characters = listOf(
        StudioChar("c1", "গ্লাস বয় (3D)", false, hasGlasses = true, hasBeard = false,
            skinColor = Color.parseColor("#F5CBA7"), hairColor = Color.parseColor("#4E342E"),
            defaultShirt = Color.parseColor("#F5F5F5"), defaultPants = Color.parseColor("#37474F")),
        StudioChar("c2", "কার্লি গার্ল", true, hasGlasses = true, hasBeard = false,
            skinColor = Color.parseColor("#FAD7A0"), hairColor = Color.parseColor("#212121"),
            defaultShirt = Color.parseColor("#CFD8DC"), defaultPants = Color.parseColor("#263238")),
        StudioChar("c3", "রেড ভেস্ট", false, hasGlasses = true, hasBeard = false,
            skinColor = Color.parseColor("#F5CBA7"), hairColor = Color.parseColor("#2C2C2C"),
            defaultShirt = Color.parseColor("#C62828"), defaultPants = Color.parseColor("#1A237E")),
        StudioChar("c4", "স্মার্ট বয়", false, hasGlasses = false, hasBeard = false,
            skinColor = Color.parseColor("#F3C69F"), hairColor = Color.parseColor("#5D4037"),
            defaultShirt = Color.parseColor("#D7CCC8"), defaultPants = Color.parseColor("#212121")),
        StudioChar("c5", "হুডি গার্ল", true, hasGlasses = false, hasBeard = false,
            skinColor = Color.parseColor("#FAD7A0"), hairColor = Color.parseColor("#4E342E"),
            defaultShirt = Color.parseColor("#FAFAFA"), defaultPants = Color.parseColor("#455A64")),
        StudioChar("c6", "দাড়িওয়ালা ভাই", false, hasGlasses = false, hasBeard = true,
            skinColor = Color.parseColor("#F5CBA7"), hairColor = Color.parseColor("#3E2723"),
            defaultShirt = Color.parseColor("#D86A42"), defaultPants = Color.parseColor("#3E2723")),
        StudioChar("c7", "অফিস টাই", false, hasGlasses = false, hasBeard = true,
            skinColor = Color.parseColor("#E0AC69"), hairColor = Color.parseColor("#212121"),
            defaultShirt = Color.parseColor("#FBE9E7"), defaultPants = Color.parseColor("#37474F"))
    )

    // Cloths Bar পোশাকের তালিকা
    private val clothOutfits = listOf(
        ClothOutfit("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false),
        ClothOutfit("রেড সোয়েটার", Color.parseColor("#C62828"), Color.parseColor("#1A237E"), true),
        ClothOutfit("অরেঞ্জ পোলো", Color.parseColor("#D86A42"), Color.parseColor("#3E2723"), false),
        ClothOutfit("অফিস টাই", Color.parseColor("#ECEFF1"), Color.parseColor("#263238"), true),
        ClothOutfit("হুডি স্টাইল", Color.parseColor("#FFFFFF"), Color.parseColor("#455A64"), false),
        ClothOutfit("ব্লু ক্যাজুয়াল", Color.parseColor("#1E88E5"), Color.parseColor("#212121"), false)
    )

    // Voice Bar কণ্ঠের তালিকা
    private val voices = listOf(
        StudioVoice("Neutral", 1.00f, 0.96f),
        StudioVoice("Boy", 1.15f, 1.00f),
        StudioVoice("Girl", 1.30f, 1.02f),
        StudioVoice("দাদু", 0.72f, 0.84f),
        StudioVoice("Cartoon", 1.42f, 1.10f)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101014"))
            setPadding(16, 80, 16, 16)
        }

        // ১. আলাদা স্ট্যাটাস ও মেনু বার (Character Bar | Voice Bar | Cloths Bar)
        val topMenuBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnCharBar = makeTopBarButton("👤 Character Bar") { toggleTab(ActiveTab.CHARACTER) }
        val btnVoiceBar = makeTopBarButton("🎙️ Voice Bar") { toggleTab(ActiveTab.VOICE) }
        val btnClothsBar = makeTopBarButton("👕 Cloths Bar") { toggleTab(ActiveTab.CLOTHS) }

        topMenuBar.addView(btnCharBar)
        topMenuBar.addView(btnVoiceBar)
        topMenuBar.addView(btnClothsBar)
        root.addView(topMenuBar)

        // ২. সিলেক্ট করা মেনুর অপশন ড্রয়ার (Character Bar চাপলে সব ক্যারেক্টার এখানে শো হবে)
        subDrawerContainer = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, 8, 0, 6)
        }
        subDrawerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        subDrawerContainer.addView(subDrawerRow)
        root.addView(subDrawerContainer)

        // ৩. স্ট্যাটাস বার (বর্তমান ক্যারেক্টার, ভয়েস ও ড্রেস দেখাবে)
        statusBarText = TextView(this).apply {
            text = "Character: ${characters[0].title}  |  Voice: ${currentVoice.name}  |  Cloth: ${currentCloth.name}"
            setTextColor(Color.parseColor("#80CBC4"))
            textSize = 11f
            setBackgroundColor(Color.parseColor("#1B1B22"))
            setPadding(12, 8, 12, 8)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 8) }
            layoutParams = lp
        }
        root.addView(statusBarText)

        // ৪. Main Editing Board (ক্যারেক্টার এডিটিং ও অ্যানিমেশন বোর্ড)
        editingBoard = EditingBoardView(this).apply {
            setCharacter(characters[0])
            setCloth(currentCloth)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(editingBoard)

        // ৫. টেক্সট দিয়ে কথা বলানোর ইনপুট ও বাটন
        val scriptRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 8, 0, 6)
        }
        etScript = EditText(this).apply {
            hint = "এখানে লিখুন যা ক্যারেক্টারকে দিয়ে বলাতে চান..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 13f
            setBackgroundColor(Color.parseColor("#1E1E26"))
            setPadding(14, 12, 14, 12)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnSpeak = Button(this).apply {
            text = "▶️ বলো"
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { speakScriptInBoard() }
        }
        scriptRow.addView(etScript)
        scriptRow.addView(btnSpeak)
        root.addView(scriptRow)

        // ৬. নিজের ভয়েস রেকর্ড ও ডাউনলোড বাটন (সবসময় দৃশ্যমান)
        val bottomActionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        btnMicRecord = Button(this).apply {
            text = "🎙️ নিজের ভয়েস"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!isRecordingVoice) startMyVoice() else stopMyVoice() }
        }

        btnDownload = Button(this).apply {
            text = "⬇️ ডাউনলোড"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(10, 0, 0, 0) }
            setOnClickListener { saveCurrentBoardSnapshotToGallery() }
        }

        bottomActionRow.addView(btnMicRecord)
        bottomActionRow.addView(btnDownload)
        root.addView(bottomActionRow)

        setContentView(root)
    }

    private fun makeTopBarButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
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

    private fun toggleTab(tab: ActiveTab) {
        if (activeTab == tab && subDrawerContainer.visibility == View.VISIBLE) {
            subDrawerContainer.visibility = View.GONE
            activeTab = null
            return
        }
        activeTab = tab
        subDrawerRow.removeAllViews()
        subDrawerContainer.visibility = View.VISIBLE

        when (tab) {
            ActiveTab.CHARACTER -> {
                characters.forEach { ch ->
                    subDrawerRow.addView(makeSubItemButton(ch.title) {
                        editingBoard.setCharacter(ch)
                        updateStatusText(ch)
                    })
                }
            }
            ActiveTab.VOICE -> {
                voices.forEach { v ->
                    subDrawerRow.addView(makeSubItemButton(v.name) {
                        currentVoice = v
                        tts?.setPitch(v.pitch)
                        tts?.setSpeechRate(v.rate)
                        updateStatusText(editingBoard.currentChar)
                    })
                }
            }
            ActiveTab.CLOTHS -> {
                clothOutfits.forEach { cloth ->
                    subDrawerRow.addView(makeSubItemButton(cloth.name) {
                        currentCloth = cloth
                        editingBoard.setCloth(cloth)
                        updateStatusText(editingBoard.currentChar)
                    })
                }
            }
        }
    }

    private fun makeSubItemButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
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

    private fun updateStatusText(ch: StudioChar?) {
        val cName = ch?.title ?: "None"
        statusBarText.text = "Character: $cName  |  Voice: ${currentVoice.name}  |  Cloth: ${currentCloth.name}"
    }

    // টেক্সট লিখে ক্যারেক্টারকে দিয়ে কথা বলানো
    private fun speakScriptInBoard() {
        val text = etScript.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "আগে কিছু লিখুন!", Toast.LENGTH_SHORT).show()
            return
        }

        // প্রম্পটে ক্যারেক্টারের নাম থাকলে অটো সিলেক্ট করা
        characters.firstOrNull { text.contains(it.title.substringBefore(" ")) }?.let { matchedChar ->
            editingBoard.setCharacter(matchedChar)
            updateStatusText(matchedChar)
        }

        // "ব্যাগ" বা "হাঁট" থাকলে বোর্ডে অ্যাকশন পাঠানো
        val wantsBag = text.contains("ব্যাগ") || text.contains("bag", ignoreCase = true)
        val wantsWalk = text.contains("হাঁট") || text.contains("চল") || text.contains("walk", ignoreCase = true) || wantsBag
        editingBoard.setActionFlags(hasBag = wantsBag, isWalking = wantsWalk)

        tts?.setPitch(currentVoice.pitch)
        tts?.setSpeechRate(currentVoice.rate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "BOARD_SPEAK")

        val durationMs = (text.length * 90L / currentVoice.rate).toLong().coerceIn(1500L, 12000L)
        editingBoard.startTalking(durationMs)
    }

    // নিজের ভয়েস রেকর্ড করে রিয়েল-টাইমে ক্যারেক্টার দিয়ে কথা বলানো
    private fun startMyVoice() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 501)
            return
        }
        isRecordingVoice = true
        btnMicRecord.text = "⏹️ থামুন"

        val outFile = File(cacheDir, "my_board_voice_${System.currentTimeMillis()}.m4a")
        recordedVoiceFile = outFile

        audioRecorder = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(44100)
            setAudioEncodingBitRate(128000)
            setOutputFile(outFile.absolutePath)
            prepare()
            start()
        }

        val minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        ampReader = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf).apply {
            startRecording()
        }

        Thread {
            val buf = ShortArray(minBuf)
            while (isRecordingVoice) {
                val n = ampReader?.read(buf, 0, minBuf) ?: 0
                if (n > 0) {
                    var sum = 0L
                    for (i in 0 until n) sum += abs(buf[i].toInt())
                    val level = ((sum / n) / 2400f).coerceIn(0f, 1.2f)
                    runOnUiThread { editingBoard.setLiveVoiceLevel(level) }
                }
                Thread.sleep(30)
            }
        }.start()
    }

    private fun stopMyVoice() {
        isRecordingVoice = false
        btnMicRecord.text = "🎙️ নিজের ভয়েস"
        editingBoard.setLiveVoiceLevel(0f)
        try { audioRecorder?.stop(); audioRecorder?.release() } catch (_: Exception) {}
        audioRecorder = null
        try { ampReader?.stop(); ampReader?.release() } catch (_: Exception) {}
        ampReader = null
        Toast.makeText(this, "ভয়েস রেকর্ড সম্পন্ন হয়েছে!", Toast.LENGTH_SHORT).show()
    }

    // ডাউনলোড বাটনে চাপলে বোর্ডের ছবি গ্যালারিতে সেভ করা
    private fun saveCurrentBoardSnapshotToGallery() {
        val w = editingBoard.width
        val h = editingBoard.height
        if (w <= 0 || h <= 0) return

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        editingBoard.draw(Canvas(bmp))

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Avatar_Board_${System.currentTimeMillis()}.png")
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
            Toast.makeText(this, "গ্যালারিতে (Pictures/AvatarStudio) সেভ হয়েছে!", Toast.LENGTH_LONG).show()
        }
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
        tts?.stop(); tts?.shutdown()
        super.onDestroy()
    }
}

// Main Editing Board: আপনার পাঠানো ক্যারেক্টার স্টাইল + লিপ-সিং + হাত-পা অ্যানিমেশন
class EditingBoardView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var currentChar: StudioChar? = null
        private set
    private var cloth: ClothOutfit = ClothOutfit("ক্লাসিক", Color.WHITE, Color.DKGRAY)
    private var talkUntil = 0L
    private var liveLevel = 0f
    private var tick = 0f
    private var hasBag = false
    private var isWalking = false

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
    }

    init {
        post(object : Runnable {
            override fun run() {
                tick += 0.2f
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setCharacter(ch: StudioChar) {
        currentChar = ch
        cloth = ClothOutfit("ডিফল্ট", ch.defaultShirt, ch.defaultPants, false)
        invalidate()
    }

    fun setCloth(newCloth: ClothOutfit) {
        cloth = newCloth
        invalidate()
    }

    fun startTalking(durationMs: Long) {
        talkUntil = System.currentTimeMillis() + durationMs
    }

    fun setLiveVoiceLevel(level: Float) {
        liveLevel = level
    }

    fun setActionFlags(hasBag: Boolean, isWalking: Boolean) {
        this.hasBag = hasBag
        this.isWalking = isWalking
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val ch = currentChar ?: return

        canvas.drawColor(Color.parseColor("#F7F8FA"))

        val isTalking = System.currentTimeMillis() < talkUntil || liveLevel > 0.08f
        val wave = when {
            liveLevel > 0.08f -> liveLevel * abs(sin(tick * 2.2f))
            isTalking -> abs(sin(tick * 2.2f))
            else -> 0f
        }

        val cx = width / 2f
        val groundY = height * 0.88f
        val bounce = wave * 12f
        val hipY = groundY - 145f - bounce
        val shY = hipY - 135f
        val headY = shY - 88f

        // পা ও জুতা (হাঁটার অ্যানিমেশন সক্রিয় থাকলে)
        stroke.color = cloth.bottomColor
        stroke.strokeWidth = 24f
        val isActive = System.currentTimeMillis() < talkUntil || liveLevel > 0.08f
        val legSwing = if (isWalking && isActive) sin(tick * 1.4f) * 28f else wave * 18f * sin(tick)
        canvas.drawLine(cx - 32f, hipY, cx - 36f + legSwing, groundY - 22f, stroke)
        canvas.drawLine(cx + 32f, hipY, cx + 36f - legSwing, groundY - 22f, stroke)

        fill.color = Color.parseColor("#6D4C41")
        canvas.drawRoundRect(RectF(cx - 68f + legSwing, groundY - 32f, cx - 10f + legSwing, groundY), 14f, 14f, fill)
        canvas.drawRoundRect(RectF(cx + 10f - legSwing, groundY - 32f, cx + 68f - legSwing, groundY), 14f, 14f, fill)

        // হাত ও গ্লাভস/কব্জি (কথা বললে হাত উঠবে-নামবে)
        val armWave = wave * 42f
        val rightHandX = if (hasBag) cx + 70f else cx + 96f
        val rightHandY = shY + 75f - armWave + (if (hasBag) 30f else 0f)
        stroke.color = ch.skinColor
        stroke.strokeWidth = 18f
        canvas.drawLine(cx - 56f, shY + 12f, cx - 96f, shY + 75f - armWave, stroke)
        canvas.drawLine(cx + 56f, shY + 12f, rightHandX, rightHandY, stroke)

        fill.color = ch.skinColor
        canvas.drawCircle(cx - 96f, shY + 75f - armWave, 14f, fill)
        canvas.drawCircle(rightHandX, rightHandY, 14f, fill)

        // প্রম্পটে "ব্যাগ" থাকলে ডান হাতে ব্যাগ
        if (hasBag) {
            fill.color = Color.parseColor("#8D6E63")
            stroke.color = Color.BLACK
            stroke.strokeWidth = 5f
            val bagRect = RectF(rightHandX - 24f, rightHandY + 12f, rightHandX + 24f, rightHandY + 62f)
            canvas.drawRoundRect(bagRect, 10f, 10f, fill)
            canvas.drawRoundRect(bagRect, 10f, 10f, stroke)
            canvas.drawArc(RectF(rightHandX - 12f, rightHandY - 2f, rightHandX + 12f, rightHandY + 20f), 180f, 180f, false, stroke)
        }

        // প্যান্ট / শর্টস
        fill.color = cloth.bottomColor
        canvas.drawRoundRect(RectF(cx - 54f, hipY - 24f, cx + 54f, hipY + 26f), 14f, 14f, fill)

        // শার্ট / ড্রেস
        fill.color = cloth.topColor
        canvas.drawRoundRect(RectF(cx - 58f, shY, cx + 58f, hipY - 12f), 20f, 20f, fill)

        // টাই বা ভেস্ট (Cloths Bar-এর অপশন অনুযায়ী)
        if (cloth.hasTieOrVest) {
            fill.color = Color.parseColor("#1A237E")
            canvas.drawRect(cx - 6f, shY + 12f, cx + 6f, hipY - 24f, fill)
        }

        // মাথা ও চুল
        fill.color = ch.skinColor
        canvas.drawCircle(cx, headY, 58f, fill)

        fill.color = ch.hairColor
        if (ch.isFemale) {
            canvas.drawArc(RectF(cx - 64f, headY - 64f, cx + 64f, headY + 35f), 170f, 200f, true, fill)
        } else {
            canvas.drawArc(RectF(cx - 60f, headY - 62f, cx + 60f, headY - 6f), 180f, 180f, true, fill)
        }

        // দাড়ি (যদি ক্যারেক্টারের থাকে)
        if (ch.hasBeard) {
            fill.color = ch.hairColor
            canvas.drawArc(RectF(cx - 48f, headY + 4f, cx + 48f, headY + 58f), 0f, 180f, true, fill)
        }

        // চোখ ও চশমা
        fill.color = Color.WHITE
        canvas.drawCircle(cx - 20f, headY - 8f, 12f, fill)
        canvas.drawCircle(cx + 20f, headY - 8f, 12f, fill)
        fill.color = Color.BLACK
        canvas.drawCircle(cx - 18f, headY - 8f, 5f, fill)
        canvas.drawCircle(cx + 22f, headY - 8f, 5f, fill)

        if (ch.hasGlasses) {
            stroke.color = Color.BLACK
            stroke.strokeWidth = 4f
            canvas.drawRect(RectF(cx - 34f, headY - 20f, cx - 6f, headY + 4f), stroke)
            canvas.drawRect(RectF(cx + 6f, headY - 20f, cx + 34f, headY + 4f), stroke)
            canvas.drawLine(cx - 6f, headY - 8f, cx + 6f, headY - 8f, stroke)
        }

        // লিপ-সিং ঠোঁট/মুখ
        val mouthH = 6f + (wave * 24f)
        fill.color = Color.parseColor("#880E4F")
        canvas.drawOval(RectF(cx - 18f, headY + 24f - mouthH / 2f, cx + 18f, headY + 24f + mouthH / 2f), fill)
    }
}
