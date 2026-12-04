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
import kotlin.math.cos
import kotlin.math.sin

// ১২টি রাবার-হোস 2D ক্যারেক্টার প্রোফাইল
data class RigCharacter(
    val id: Int,
    val name: String,
    val skinColor: Int,
    val shirtColor: Int,
    val shortsColor: Int,
    val shoeColor: Int,
    val hairType: Int, // 0=spiky strands (ভিডিওর মতো), 1=classic hair, 2=cap, 3=ponytail
    val hasGlasses: Boolean = false
)

// মুখের ভঙ্গি (Visemes - ঠিক ভিডিওর মতো)
enum class MouthShape {
    SMILE_CLOSED,   // সাধারণ হাসি
    TEETH_GRIN,     // দাঁত বের করে হাসি/কথা
    OPEN_TALK,      // হাঁ করে কথা (জিহ্বাসহ)
    ROUND_O,        // গোল মুখ ('ও' / 'উ' উচ্চারণ)
    PRESSED_M       // ঠোঁট চেপে ধরা ('ম' / 'ব' / 'প')
}

// হাতের ভঙ্গি (Gestures - ভিডিওর মতো)
enum class ArmPose {
    IDLE_DOWN,      // হাত নিচে নামানো
    HANDS_ON_HIPS,  // কোমরে হাত বাঁকা করে রাখা (ভিডিওর 0:03 এর মতো)
    SHRUG_OPEN,     // দুই হাত ও গ্লাভস মেলে ধরা (ভিডিওর 0:11 এর মতো)
    POINT_EXPLAIN   // এক হাত তুলে বোঝানো
}

class CartoonRigStudioActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var avatarView: RubberHoseAvatarView
    private lateinit var etScript: EditText
    private lateinit var btnSpeakText: Button
    private lateinit var btnMicRecord: Button
    private lateinit var btnBgToggle: Button
    private lateinit var btnSaveGallery: Button
    private lateinit var tvStatus: TextView

    private var tts: TextToSpeech? = null
    private var isMicRecording = false
    private var isTtsSpeaking = false
    private var audioRecord: AudioRecord? = null
    private var tempExportFile: File? = null
    private var videoRecorder: CanvasVideoRecorder? = null
    private var bgMode = 0 // 0 = Transparent PNG Grid, 1 = Green Screen (Chroma), 2 = Street Scene

    // ১২টি ভিন্ন ক্যারেক্টার
    private val characterList = listOf(
        RigCharacter(1, "জহির (ক্লাসিক)", Color.parseColor("#F5CBA7"), Color.parseColor("#E53935"), Color.parseColor("#3949AB"), Color.parseColor("#795548"), hairType = 0),
        RigCharacter(2, "সায়রা", Color.parseColor("#FAD7A0"), Color.parseColor("#D81B60"), Color.parseColor("#5E35B1"), Color.parseColor("#4E342E"), hairType = 3),
        RigCharacter(3, "দাদুভাই", Color.parseColor("#EDBB99"), Color.parseColor("#ECEFF1"), Color.parseColor("#455A64"), Color.parseColor("#3E2723"), hairType = 0, hasGlasses = true),
        RigCharacter(4, "পুলিশ", Color.parseColor("#E0AC69"), Color.parseColor("#1B4F72"), Color.parseColor("#154360"), Color.BLACK, hairType = 2),
        RigCharacter(5, "ডাক্তার", Color.parseColor("#FFE0B2"), Color.WHITE, Color.parseColor("#00796B"), Color.parseColor("#37474F"), hairType = 1, hasGlasses = true),
        RigCharacter(6, "রিকশা মামা", Color.parseColor("#C68642"), Color.parseColor("#FB8C00"), Color.parseColor("#2E7D32"), Color.parseColor("#4E342E"), hairType = 2),
        RigCharacter(7, "রোবট X", Color.parseColor("#B0BEC5"), Color.parseColor("#37474F"), Color.parseColor("#263238"), Color.BLACK, hairType = 0),
        RigCharacter(8, "মাস্টার মশাই", Color.parseColor("#F1C27D"), Color.parseColor("#6D4C41"), Color.parseColor("#3E2723"), Color.BLACK, hairType = 1, hasGlasses = true),
        RigCharacter(9, "রংবাজ", Color.parseColor("#F5CBA7"), Color.parseColor("#FDD835"), Color.parseColor("#C62828"), Color.BLACK, hairType = 0),
        RigCharacter(10, "বস", Color.parseColor("#E0AC69"), Color.parseColor("#212121"), Color.parseColor("#000000"), Color.BLACK, hairType = 1, hasGlasses = true),
        RigCharacter(11, "ছাত্র", Color.parseColor("#FFE0B2"), Color.parseColor("#43A047"), Color.parseColor("#1E88E5"), Color.parseColor("#5D4037"), hairType = 1),
        RigCharacter(12, "হিরো", Color.parseColor("#F5CBA7"), Color.parseColor("#D50000"), Color.parseColor("#0D47A1"), Color.parseColor("#B71C1C"), hairType = 1)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#141414"))
            setPadding(20, 20, 20, 20)
        }

        // ১. ১২টি ক্যারেক্টার সিলেক্টর মেনু বার
        val charScroll = HorizontalScrollView(this)
        val charRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        characterList.forEach { ch ->
            val btn = Button(this).apply {
                text = ch.name
                textSize = 12f
                setBackgroundColor(Color.parseColor("#2A2A2A"))
                setTextColor(Color.WHITE)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(6, 0, 6, 0) }
                layoutParams = lp
                setOnClickListener {
                    avatarView.setCharacter(ch)
                    tvStatus.text = "ক্যারেক্টার: ${ch.name}"
                }
            }
            charRow.addView(btn)
        }
        charScroll.addView(charRow)
        root.addView(charScroll)

        // ২. অ্যানিমেশন ক্যানভাস (রাবার-হোস রিগ)
        avatarView = RubberHoseAvatarView(this).apply {
            setCharacter(characterList[0])
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { setMargins(0, 16, 0, 16) }
        }
        root.addView(avatarView)

        tvStatus = TextView(this).apply {
            text = "টেক্সট লিখুন অথবা মাইকে বলুন—অ্যাভাটার হুবহু অভিনয় করবে!"
            setTextColor(Color.parseColor("#81C784"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 10)
        }
        root.addView(tvStatus)

        // ৩. টেক্সট লিখে বলানোর ইনপুট বক্স
        val textRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        etScript = EditText(this).apply {
            hint = "এখানে লিখুন (যেমন: কিরে জহির কি খবর?)"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#222222"))
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnSpeakText = Button(this).apply {
            text = "▶️ বলো"
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { speakWrittenText() }
        }
        textRow.addView(etScript)
        textRow.addView(btnSpeakText)
        root.addView(textRow)

        // ৪. ভয়েস রেকর্ড, ব্যাকগ্রাউন্ড মোড (PNG/Green) এবং গ্যালারি ডাউনলোড বাটন
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 14, 0, 0)
        }

        btnMicRecord = Button(this).apply {
            text = "🎙️ ভয়েস"
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (!isMicRecording) checkMicAndStart() else stopMicRecording()
            }
        }

        btnBgToggle = Button(this).apply {
            text = "🖼️ BG: PNG"
            setBackgroundColor(Color.parseColor("#546E7A"))
            setTextColor(Color.WHITE)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(12, 0, 12, 0) }
            layoutParams = lp
            setOnClickListener {
                bgMode = (bgMode + 1) % 3
                avatarView.setBackgroundMode(bgMode)
                text = when (bgMode) {
                    0 -> "🖼️ BG: PNG"
                    1 -> "🟩 BG: Green"
                    else -> "🏙️ BG: Scene"
                }
            }
        }

        btnSaveGallery = Button(this).apply {
            text = "⬇️ ডাউনলোড"
            setBackgroundColor(Color.parseColor("#43A047"))
            setTextColor(Color.WHITE)
            setOnClickListener { exportAnimationToGallery() }
        }

        actionRow.addView(btnMicRecord)
        actionRow.addView(btnBgToggle)
        actionRow.addView(btnSaveGallery)
        root.addView(actionRow)

        setContentView(root)
    }

    // --- টেক্সট-টু-স্পিচ ও অক্ষর অনুযায়ী লিপ-সিং ইঞ্জিন ---
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("bn", "BD"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.US
            }
        }
    }

    private fun speakWrittenText() {
        val text = etScript.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "আগে কিছু লিখুন!", Toast.LENGTH_SHORT).show()
            return
        }

        isTtsSpeaking = true
        tvStatus.text = "🗣️ অ্যাভাটার কথা বলছে..."

        // কথার ধরন অনুযায়ী অঙ্গভঙ্গি (প্রশ্নবোধক হলে দুই হাত মেলে ধরবে, বিস্ময় হলে হাত কোমরে রাখবে)
        val sentenceMoodPose = when {
            text.contains("?") || text.contains("কি") || text.contains("কেন") -> ArmPose.SHRUG_OPEN
            text.contains("!") || text.contains("আরে") -> ArmPose.HANDS_ON_HIPS
            else -> ArmPose.POINT_EXPLAIN
        }
        avatarView.setTargetPose(sentenceMoodPose)

        // অক্ষর ধরে ধরে হুবহু Viseme (মুখের শেপ) সিকোয়েন্স চালানো
        Thread {
            for (ch in text) {
                if (!isTtsSpeaking) break
                val viseme = mapCharToViseme(ch)
                val intensity = if (ch == ' ') 0.1f else 0.9f
                runOnUiThread {
                    avatarView.driveAnimation(intensity, viseme)
                }
                Thread.sleep(if (ch == ' ') 110L else 85L)
            }
            runOnUiThread {
                isTtsSpeaking = false
                avatarView.driveAnimation(0f, MouthShape.SMILE_CLOSED)
                avatarView.setTargetPose(ArmPose.IDLE_DOWN)
                tvStatus.text = "✅ বলা শেষ! ডাউনলোড করতে নিচে চাপুন।"
            }
        }.start()

        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "AVATAR_UTTERANCE")
    }

    // বাংলা ও ইংরেজি অক্ষর অনুযায়ী ঠোঁটের শেপ ম্যাপিং
    private fun mapCharToViseme(c: Char): MouthShape {
        return when (c.lowercaseChar()) {
            ' ', '.', ',' -> MouthShape.SMILE_CLOSED
            'o', 'u', 'ও', 'উ', 'ঊ', 'ো', 'ু', 'ূ' -> MouthShape.ROUND_O
            'm', 'b', 'p', 'ম', 'ব', 'প', 'ভ', 'ফ' -> MouthShape.PRESSED_M
            'e', 'i', 'এ', 'ই', 'ঈ', 'ে', 'ি', 'ী', 'স', 'শ', 'চ', 'জ' -> MouthShape.TEETH_GRIN
            else -> MouthShape.OPEN_TALK
        }
    }

    // --- রিয়েল-টাইম মাইক্রোফোন ভয়েস অনুকরণ ---
    private fun checkMicAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 202)
        } else {
            startMicRecording()
        }
    }

    private fun startMicRecording() {
        isMicRecording = true
        btnMicRecord.text = "⏹️ থামুন"
        tvStatus.text = "🔴 ভয়েস চলছে... কথা বলুন!"
        tempExportFile = File(cacheDir, "cartoon_rig_${System.currentTimeMillis()}.mp4")

        // CanvasVideoRecorder দিয়ে ক্যানভাস ফ্রেম সরাসরি MP4 তে রেকর্ড করুন
        videoRecorder = CanvasVideoRecorder(avatarView, width = 720, height = 1280, fps = 30)
        videoRecorder?.startRecording(tempExportFile!!)

        val bufferSize = AudioRecord.getMinBufferSize(
            16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC, 16000,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize
            )
            audioRecord?.startRecording()
        }

        Thread {
            val buffer = ShortArray(bufferSize)
            var frameCount = 0
            while (isMicRecording) {
                val read = audioRecord?.read(buffer, 0, bufferSize) ?: 0
                if (read > 0) {
                    var sum = 0L
                    for (i in 0 until read) sum += abs(buffer[i].toInt())
                    val amp = ((sum / read).toFloat() / 2800f).coerceIn(0f, 1.3f)

                    // ভয়েসের তীব্রতা অনুযায়ী মুখের শেপ ও হাতের পোজ পরিবর্তন
                    val shape = when {
                        amp < 0.08f -> MouthShape.SMILE_CLOSED
                        amp < 0.30f -> MouthShape.PRESSED_M
                        amp < 0.55f -> MouthShape.TEETH_GRIN
                        amp < 0.85f -> MouthShape.OPEN_TALK
                        else -> MouthShape.ROUND_O
                    }

                    frameCount++
                    runOnUiThread {
                        if (amp > 0.25f && frameCount % 35 == 0) {
                            val poses = listOf(ArmPose.HANDS_ON_HIPS, ArmPose.SHRUG_OPEN, ArmPose.POINT_EXPLAIN)
                            avatarView.setTargetPose(poses.random())
                        } else if (amp <= 0.08f && frameCount % 50 == 0) {
                            avatarView.setTargetPose(ArmPose.IDLE_DOWN)
                        }
                        avatarView.driveAnimation(amp, shape)
                    }
                }
                Thread.sleep(30)
            }
        }.start()
    }

    private fun stopMicRecording() {
        isMicRecording = false
        btnMicRecord.text = "🎙️ ভয়েস"
        avatarView.driveAnimation(0f, MouthShape.SMILE_CLOSED)
        avatarView.setTargetPose(ArmPose.IDLE_DOWN)
        try {
            audioRecord?.stop()
            audioRecord?.release()
            audioRecord = null
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val rec = videoRecorder
        val outFile = videoRecorder?.stopRecording()
        videoRecorder = null

        // রেকর্ডিং সফল হলে ডাউনলোড সক্রিয় করুন, না হলে ত্রুটি দেখান
        if (rec != null && rec.hasValidOutput() && outFile != null) {
            tvStatus.text = "✅ রেকর্ডিং সম্পন্ন! এখন ডাউনলোড বাটনে ক্লিক করুন।"
        } else {
            tvStatus.text = "⚠️ ভিডিও রেকর্ড করতে পারা যায়নি: ${rec?.errorMessage() ?: "unknown"}"
        }
    }

    // গ্যালারিতে ভিডিও/PNG সেভ করার ফাংশন — রেকর্ড করা বা ভালো MP4 থাকলে সেটা সেভ করে,
    // না থাকলে বর্তমান ফ্রেম স্বচ্ছ PNG হিসেবে সেভ করে
    private fun exportAnimationToGallery() {
        // ১. রেকর্ড করা MP4 ফাইল থাকলে ও ফাইল ভালো থাকলে সরাসরি গ্যালারিতে সেভ
        val file = tempExportFile
        if (file != null && file.exists() && file.length() > 1024L) {
            saveMp4ToGallery(this, file)
            return
        }
        // ২. অন্যথা ক্যানভাসের বর্তমান ফ্রেমটি স্বচ্ছ PNG হিসেবে গ্যালারিতে সেভ
        val bitmap = Bitmap.createBitmap(avatarView.width, avatarView.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        avatarView.isExportingTransparent = true
        avatarView.draw(canvas)
        avatarView.isExportingTransparent = false

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Avatar_Pose_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AvatarStudio")
            }
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            contentResolver.openOutputStream(it)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            Toast.makeText(this, "ট্রান্সপারেন্ট PNG গ্যালারিতে সেভ হয়েছে!", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

// =========================================================================
// কাস্টম রাবার-হোস কার্টুন রেন্ডারার (হুবহু আপলোড করা ভিডিওর স্টাইল ও অ্যানিমেশন)
// =========================================================================
class RubberHoseAvatarView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var character: RigCharacter? = null
    private var speechAmp = 0f
    private var currentMouth = MouthShape.SMILE_CLOSED
    private var currentPose = ArmPose.IDLE_DOWN
    private var bgMode = 0
    var isExportingTransparent = false

    private var timeTick = 0f
    private var blinkTimer = 0
    private var isBlinking = false

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    init {
        // প্রতি ৩০ মিলিসেকেন্ডে স্বাভাবিকভাবে চোখের পলক ও শ্বাস-প্রশ্বাসের অ্যানিমেশন লুপ
        post(object : Runnable {
            override fun run() {
                timeTick += 0.12f
                blinkTimer++
                if (blinkTimer > 95) {
                    isBlinking = true
                    if (blinkTimer > 101) {
                        isBlinking = false
                        blinkTimer = 0
                    }
                }
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setCharacter(ch: RigCharacter) {
        character = ch
        invalidate()
    }

    fun setTargetPose(pose: ArmPose) {
        currentPose = pose
    }

    fun setBackgroundMode(mode: Int) {
        bgMode = mode
        invalidate()
    }

    fun driveAnimation(amplitude: Float, mouth: MouthShape) {
        speechAmp = amplitude
        currentMouth = mouth
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val ch = character ?: return

        // ১. ব্যাকগ্রাউন্ড রেন্ডারিং
        if (isExportingTransparent) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        } else {
            when (bgMode) {
                0 -> drawCheckerboard(canvas) // PNG ট্রান্সপারেন্ট গ্রিড
                1 -> canvas.drawColor(Color.parseColor("#00FF00")) // Chroma Green
                2 -> drawStreetScene(canvas) // ভিডিওর মতো রাস্তার ব্যাকগ্রাউন্ড
            }
        }

        val cx = width / 2f
        val groundY = height * 0.84f

        // কথার সাথে হাঁটু ভাঁজ ও শরীরের বাউন্স (Squash & Stretch)
        val kneeBend = if (speechAmp > 0.08f) abs(sin(timeTick * 2.2f)) * 18f * speechAmp else sin(timeTick * 0.8f) * 3f
        val hipY = groundY - 155f + kneeBend
        val shoulderY = hipY - 145f + (kneeBend * 0.3f)
        val headY = shoulderY - 95f

        // ২. পা ও বড় কার্টুন জুতা (Feet stay planted, knees bend outward like video!)
        drawLegsAndShoes(canvas, cx, hipY, groundY, kneeBend, ch)

        // ৩. রাবার-হোস হাত ও সাদা কার্টুন গ্লাভস (কোমরে হাত / দুই হাত মেলে ধরা / ঝুলানো)
        drawRubberHoseArms(canvas, cx, shoulderY, hipY, ch)

        // ৪. শরীর (V-Neck Shirt + Shorts)
        drawTorsoAndShorts(canvas, cx, shoulderY, hipY, ch)

        // ৫. মাথা, চোখ (পলক + মণি নড়াচড়া) এবং মাল্টি-ভিসেম মুখ
        drawHeadAndFace(canvas, cx, headY, ch)
    }

    private fun drawLegsAndShoes(canvas: Canvas, cx: Float, hipY: Float, groundY: Float, kneeBend: Float, ch: RigCharacter) {
        val leftHipX = cx - 38f
        val rightHipX = cx + 38f
        val leftFootX = cx - 48f
        val rightFootX = cx + 48f
        val kneeOut = kneeBend * 1.1f // হাঁটু বাইরের দিকে ভাঁজ হওয়া

        // বাম ও ডান পা (Bezier Curve দিয়ে স্মুথ রাবার-হোস পা)
        fillPaint.color = ch.skinColor
        for (side in listOf(-1, 1)) {
            val hx = if (side == -1) leftHipX else rightHipX
            val fx = if (side == -1) leftFootX else rightFootX
            val kx = hx + (side * kneeOut)
            val ky = (hipY + groundY) / 2f

            path.reset()
            path.moveTo(hx - 14f, hipY)
            path.quadTo(kx - 14f, ky, fx - 13f, groundY - 25f)
            path.lineTo(fx + 13f, groundY - 25f)
            path.quadTo(kx + 14f, ky, hx + 14f, hipY)
            path.close()
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)
        }

        // বড় বাদামী কার্টুন জুতা (Oversized Cartoon Shoes)
        fillPaint.color = ch.shoeColor
        val leftShoeRect = RectF(leftFootX - 68f, groundY - 42f, leftFootX + 24f, groundY + 6f)
        val rightShoeRect = RectF(rightFootX - 24f, groundY - 42f, rightFootX + 68f, groundY + 6f)
        canvas.drawRoundRect(leftShoeRect, 26f, 26f, fillPaint)
        canvas.drawRoundRect(leftShoeRect, 26f, 26f, strokePaint)
        canvas.drawRoundRect(rightShoeRect, 26f, 26f, fillPaint)
        canvas.drawRoundRect(rightShoeRect, 26f, 26f, strokePaint)
    }

    private fun drawRubberHoseArms(canvas: Canvas, cx: Float, shoulderY: Float, hipY: Float, ch: RigCharacter) {
        val wave = if (speechAmp > 0.05f) sin(timeTick * 2.5f) * 14f * speechAmp else sin(timeTick) * 3f

        for (side in listOf(-1, 1)) {
            val startX = cx + (side * 66f)
            val startY = shoulderY + 18f

            val elbowX: Float
            val elbowY: Float
            val handX: Float
            val handY: Float

            when (currentPose) {
                ArmPose.HANDS_ON_HIPS -> {
                    // কোমরে হাত বাঁকা করে রাখা (ভিডিওর 0:03 এর মতো)
                    elbowX = cx + (side * 125f)
                    elbowY = shoulderY + 75f + (wave * 0.4f)
                    handX = cx + (side * 76f)
                    handY = hipY - 5f
                }
                ArmPose.SHRUG_OPEN -> {
                    // দুই হাত ও গ্লাভস মেলে ধরা (ভিডিওর 0:11 এর মতো)
                    elbowX = cx + (side * 115f)
                    elbowY = shoulderY + 65f
                    handX = cx + (side * 165f)
                    handY = shoulderY + 45f - abs(wave)
                }
                ArmPose.POINT_EXPLAIN -> {
                    if (side == 1) {
                        elbowX = cx + 115f
                        elbowY = shoulderY + 30f
                        handX = cx + 145f
                        handY = shoulderY - 25f + wave
                    } else {
                        elbowX = cx - 90f
                        elbowY = shoulderY + 80f
                        handX = cx - 85f
                        handY = hipY + 35f
                    }
                }
                ArmPose.IDLE_DOWN -> {
                    elbowX = cx + (side * 92f)
                    elbowY = shoulderY + 85f
                    handX = cx + (side * 86f)
                    handY = hipY + 45f + (wave * 0.3f)
                }
            }

            // রাবার-হোস কার্ভ হাত (Tapered Curved Arm)
            fillPaint.color = ch.skinColor
            path.reset()
            path.moveTo(startX, startY - 10f)
            path.quadTo(elbowX, elbowY - 10f, handX, handY - 9f)
            path.lineTo(handX, handY + 9f)
            path.quadTo(elbowX, elbowY + 10f, startX, startY + 10f)
            path.close()
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)

            // সাদা কার্টুন গ্লাভস (White Cartoon Gloves)
            fillPaint.color = Color.WHITE
            canvas.drawCircle(handX, handY, 24f, fillPaint)
            canvas.drawCircle(handX, handY, 24f, strokePaint)
            // গ্লাভসের আঙুল/থাম্ব ডিটেইল
            canvas.drawCircle(handX - (side * 12f), handY - 14f, 9f, fillPaint)
            canvas.drawCircle(handX - (side * 12f), handY - 14f, 9f, strokePaint)
        }
    }

    private fun drawTorsoAndShorts(canvas: Canvas, cx: Float, shoulderY: Float, hipY: Float, ch: RigCharacter) {
        // শর্টস / প্যান্ট (Shorts)
        fillPaint.color = ch.shortsColor
        val shortsRect = RectF(cx - 64f, hipY - 28f, cx + 64f, hipY + 38f)
        canvas.drawRoundRect(shortsRect, 18f, 18f, fillPaint)
        canvas.drawRoundRect(shortsRect, 18f, 18f, strokePaint)

        // V-Neck শার্ট (V-Neck Shirt ঠিক ভিডিওর মতো)
        fillPaint.color = ch.shirtColor
        path.reset()
        path.moveTo(cx - 64f, shoulderY + 12f)
        path.lineTo(cx - 22f, shoulderY)
        path.lineTo(cx, shoulderY + 42f) // V-Neck কাট
        path.lineTo(cx + 22f, shoulderY)
        path.lineTo(cx + 64f, shoulderY + 12f)
        path.lineTo(cx + 68f, hipY - 12f)
        path.lineTo(cx - 68f, hipY - 12f)
        path.close()
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawHeadAndFace(canvas: Canvas, cx: Float, headY: Float, ch: RigCharacter) {
        val headTilt = if (speechAmp > 0.05f) sin(timeTick * 1.6f) * 5f * speechAmp else 0f
        canvas.save()
        canvas.rotate(headTilt, cx, headY + 65f)

        // কান (Ear)
        fillPaint.color = ch.skinColor
        canvas.drawCircle(cx - 82f, headY + 10f, 18f, fillPaint)
        canvas.drawCircle(cx - 82f, headY + 10f, 18f, strokePaint)

        // মাথা (Head Oval)
        val headRect = RectF(cx - 82f, headY - 82f, cx + 82f, headY + 78f)
        canvas.drawOval(headRect, fillPaint)
        canvas.drawOval(headRect, strokePaint)

        // চুল বা টুপি (Hair / Spiky Strands ঠিক ভিডিওর মতো)
        when (ch.hairType) {
            0 -> {
                // ভিডিওর ক্যারেক্টারের মতো মাথার ওপরে পাতলা খাড়া চুল
                for (i in -3..3) {
                    val hx = cx + (i * 18f)
                    canvas.drawLine(hx, headY - 76f, hx + (i * 3f), headY - 104f, strokePaint)
                }
            }
            1 -> {
                fillPaint.color = Color.parseColor("#212121")
                canvas.drawArc(cx - 84f, headY - 86f, cx + 84f, headY - 10f, 180f, 180f, true, fillPaint)
                canvas.drawArc(cx - 84f, headY - 86f, cx + 84f, headY - 10f, 180f, 180f, true, strokePaint)
            }
            2 -> {
                // ক্যাপ / টুপি
                fillPaint.color = Color.parseColor("#1A237E")
                canvas.drawArc(cx - 84f, headY - 88f, cx + 84f, headY - 20f, 180f, 180f, true, fillPaint)
                canvas.drawRect(cx - 84f, headY - 54f, cx + 105f, headY - 40f, fillPaint)
                canvas.drawRect(cx - 84f, headY - 54f, cx + 105f, headY - 40f, strokePaint)
            }
            3 -> {
                // মেয়ে ক্যারেক্টারের চুল
                fillPaint.color = Color.parseColor("#3E2723")
                canvas.drawArc(cx - 86f, headY - 88f, cx + 86f, headY + 20f, 175f, 190f, true, fillPaint)
            }
        }

        // চোখ ও চোখের মণি (Eyes + Blink + Pupil Look)
        val eyeY = headY - 14f
        val lookOffsetX = if (speechAmp > 0.1f) cos(timeTick * 0.9f) * 6f else 4f
        val lookOffsetY = if (speechAmp > 0.2f) -4f else 0f

        for (side in listOf(-1, 1)) {
            val ex = cx + (side * 26f)
            if (isBlinking) {
                // চোখের পাতা বন্ধ (ভিডিওর 0:00 ও 0:07 এর মতো)
                fillPaint.color = ch.skinColor
                canvas.drawCircle(ex, eyeY, 21f, fillPaint)
                canvas.drawCircle(ex, eyeY, 21f, strokePaint)
                canvas.drawLine(ex - 20f, eyeY, ex + 20f, eyeY, strokePaint)
            } else {
                fillPaint.color = Color.WHITE
                canvas.drawCircle(ex, eyeY, 21f, fillPaint)
                canvas.drawCircle(ex, eyeY, 21f, strokePaint)

                // চোখের মণি
                fillPaint.color = Color.BLACK
                canvas.drawCircle(ex + lookOffsetX, eyeY + lookOffsetY, 7f, fillPaint)
            }
            // চোখের পাপড়ি (Eyelashes)
            canvas.drawLine(ex + (side * 18f), eyeY - 8f, ex + (side * 28f), eyeY - 14f, strokePaint)
        }

        // নাক (Cute Curved Nose)
        canvas.drawArc(cx - 6f, headY + 2f, cx + 14f, headY + 22f, -60f, 160f, false, strokePaint)

        // মাল্টি-ভিসেম মুখ (Multi-Viseme Mouth - হুবহু ভিডিওর মতো)
        val mouthY = headY + 42f
        when (currentMouth) {
            MouthShape.SMILE_CLOSED -> {
                canvas.drawArc(cx - 26f, mouthY - 14f, cx + 28f, mouthY + 12f, 15f, 150f, false, strokePaint)
            }
            MouthShape.PRESSED_M -> {
                // ঠোঁট চেপে ধরা (ভিডিওর 0:04 ও 0:08 এর মতো)
                canvas.drawLine(cx - 24f, mouthY, cx + 24f, mouthY, strokePaint)
                canvas.drawArc(cx - 30f, mouthY - 8f, cx - 18f, mouthY + 8f, 90f, 180f, false, strokePaint)
                canvas.drawArc(cx + 18f, mouthY - 8f, cx + 30f, mouthY + 8f, -90f, 180f, false, strokePaint)
            }
            MouthShape.TEETH_GRIN -> {
                // দাঁত বের করে হাসি/কথা (ভিডিওর 0:02 ও 0:09 এর মতো)
                fillPaint.color = Color.WHITE
                val teethRect = RectF(cx - 28f, mouthY - 12f, cx + 28f, mouthY + 12f)
                canvas.drawRoundRect(teethRect, 12f, 12f, fillPaint)
                canvas.drawRoundRect(teethRect, 12f, 12f, strokePaint)
                canvas.drawLine(cx - 26f, mouthY, cx + 26f, mouthY, strokePaint)
                canvas.drawLine(cx - 10f, mouthY - 12f, cx - 10f, mouthY + 12f, strokePaint)
                canvas.drawLine(cx + 10f, mouthY - 12f, cx + 10f, mouthY + 12f, strokePaint)
            }
            MouthShape.OPEN_TALK -> {
                // হাঁ করে কথা + দাঁত + জিহ্বা (ভিডিওর 0:03 ও 0:10 এর মতো)
                fillPaint.color = Color.parseColor("#6A1B29")
                val openRect = RectF(cx - 28f, mouthY - 16f, cx + 28f, mouthY + 20f)
                canvas.drawRoundRect(openRect, 18f, 18f, fillPaint)
                // উপরের দাঁত
                fillPaint.color = Color.WHITE
                canvas.drawRect(cx - 20f, mouthY - 15f, cx + 20f, mouthY - 5f, fillPaint)
                // জিহ্বা
                fillPaint.color = Color.parseColor("#FF7070")
                canvas.drawArc(cx - 18f, mouthY, cx + 18f, mouthY + 22f, 180f, 180f, true, fillPaint)
                canvas.drawRoundRect(openRect, 18f, 18f, strokePaint)
            }
            MouthShape.ROUND_O -> {
                fillPaint.color = Color.parseColor("#6A1B29")
                canvas.drawOval(cx - 16f, mouthY - 14f, cx + 16f, mouthY + 18f, fillPaint)
                canvas.drawOval(cx - 16f, mouthY - 14f, cx + 16f, mouthY + 18f, strokePaint)
            }
        }

        canvas.restore()
    }

    private fun drawCheckerboard(canvas: Canvas) {
        val p1 = Paint().apply { color = Color.parseColor("#262626") }
        val p2 = Paint().apply { color = Color.parseColor("#333333") }
        val size = 36
        for (y in 0 until height step size) {
            for (x in 0 until width step size) {
                canvas.drawRect(
                    x.toFloat(), y.toFloat(), (x + size).toFloat(), (y + size).toFloat(),
                    if (((x / size) + (y / size)) % 2 == 0) p1 else p2
                )
            }
        }
    }

    private fun drawStreetScene(canvas: Canvas) {
        // ভিডিওর মতো আকাশ, ইটের দেয়াল ও ফুটপাত
        val p = Paint()
        p.color = Color.parseColor("#64B5F6")
        canvas.drawRect(0f, 0f, width.toFloat(), height * 0.35f, p)
        p.color = Color.parseColor("#C66B5B")
        canvas.drawRect(0f, height * 0.35f, width.toFloat(), height * 0.56f, p)
        p.color = Color.parseColor("#9FA8DA")
        canvas.drawRect(0f, height * 0.56f, width.toFloat(), height.toFloat(), p)
    }
}
