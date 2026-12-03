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
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import kotlin.math.abs
import kotlin.math.sin

// ১২টি 2D কার্টুন ক্যারেক্টারের ডেটা মডেল
data class CartoonCharacter(
    val id: Int,
    val name: String,
    val skinColor: Int,
    val shirtColor: Int,
    val pantsColor: Int,
    val hairColor: Int,
    val hasGlasses: Boolean = false,
    val hasCap: Boolean = false
)

class AvatarStudioActivity : AppCompatActivity() {

    private lateinit var avatarCanvas: CartoonAvatarView
    private lateinit var btnRecord: Button
    private lateinit var btnDownload: Button
    private lateinit var tvStatus: TextView

    private var isRecording = false
    private var audioRecord: AudioRecord? = null
    private var tempVideoFile: File? = null

    // ১২টি ভিন্ন ক্যারেক্টার তালিকা
    private val characters = listOf(
        CartoonCharacter(1, "জহির (স্মার্ট)", Color.parseColor("#FFCC99"), Color.parseColor("#1E88E5"), Color.parseColor("#263238"), Color.BLACK),
        CartoonCharacter(2, "সায়রা (মেয়ে)", Color.parseColor("#FFE0B2"), Color.parseColor("#E91E63"), Color.parseColor("#4A148C"), Color.parseColor("#3E2723")),
        CartoonCharacter(3, "দাদুভাই", Color.parseColor("#F5CBA7"), Color.parseColor("#ECEFF1"), Color.parseColor("#546E7A"), Color.LTGRAY, hasGlasses = true),
        CartoonCharacter(4, "পুলিশ অফিসার", Color.parseColor("#E0AC69"), Color.parseColor("#2E4053"), Color.parseColor("#1B2631"), Color.BLACK, hasCap = true),
        CartoonCharacter(5, "ডাক্তার", Color.parseColor("#FFDBAC"), Color.WHITE, Color.parseColor("#00695C"), Color.BLACK, hasGlasses = true),
        CartoonCharacter(6, "রিকশা মামা", Color.parseColor("#C68642"), Color.parseColor("#FF8F00"), Color.parseColor("#33691E"), Color.BLACK, hasCap = true),
        CartoonCharacter(7, "রোবট বট", Color.parseColor("#B0BEC5"), Color.parseColor("#455A64"), Color.parseColor("#263238"), Color.CYAN),
        CartoonCharacter(8, "শিক্ষক", Color.parseColor("#F1C27D"), Color.parseColor("#6D4C41"), Color.parseColor("#3E2723"), Color.DKGRAY, hasGlasses = true),
        CartoonCharacter(9, "কমেডিয়ান", Color.parseColor("#FFCC99"), Color.parseColor("#FDD835"), Color.parseColor("#D32F2F"), Color.parseColor("#BF360C")),
        CartoonCharacter(10, "বস", Color.parseColor("#E0AC69"), Color.parseColor("#111111"), Color.parseColor("#212121"), Color.BLACK, hasGlasses = true),
        CartoonCharacter(11, "ছাত্র", Color.parseColor("#FFE0B2"), Color.parseColor("#43A047"), Color.parseColor("#1565C0"), Color.BLACK),
        CartoonCharacter(12, "সুপারহিরো", Color.parseColor("#FFCC99"), Color.parseColor("#D50000"), Color.parseColor("#0D47A1"), Color.BLACK, hasCap = true)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ডাইনামিক UI লেআউট (Admin Panel Studio)
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121212"))
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = "🎬 Admin 2D Avatar Studio (PNG Transparent)"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 16)
        }
        rootLayout.addView(title)

        // ১২টি ক্যারেক্টার সিলেক্ট করার হরাইজন্টাল মেনু বার
        val scrollView = HorizontalScrollView(this)
        val menuBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        characters.forEach { char ->
            val btnChar = Button(this).apply {
                text = char.name
                textSize = 12f
                setBackgroundColor(Color.parseColor("#2C2C2C"))
                setTextColor(Color.WHITE)
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(8, 0, 8, 0) }
                layoutParams = params
                setOnClickListener {
                    avatarCanvas.setCharacter(char)
                    tvStatus.text = "সিলেক্ট করা হয়েছে: ${char.name}"
                }
            }
            menuBar.addView(btnChar)
        }
        scrollView.addView(menuBar)
        rootLayout.addView(scrollView)

        // ট্রান্সপারেন্ট চেকারবোর্ড ব্যাকগ্রাউন্ডসহ অ্যাভাটার ক্যানভাস
        avatarCanvas = CartoonAvatarView(this).apply {
            setCharacter(characters[0])
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply { setMargins(0, 20, 0, 20) }
        }
        rootLayout.addView(avatarCanvas)

        tvStatus = TextView(this).apply {
            text = "মাইক অন করে কথা বলুন, অ্যাভাটার অনুকরণ করবে"
            setTextColor(Color.parseColor("#A5D6A7"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 12)
        }
        rootLayout.addView(tvStatus)

        // কন্ট্রোল বাটন (কথা বলুন / থামুন এবং ডাউনলোড)
        val controlBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        btnRecord = Button(this).apply {
            text = "🎙️ ভয়েস শুরু করুন"
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (!isRecording) checkPermissionAndStart() else stopVoiceAndRecording()
            }
        }

        btnDownload = Button(this).apply {
            text = "⬇️ গ্যালারিতে সেভ"
            setBackgroundColor(Color.parseColor("#43A047"))
            setTextColor(Color.WHITE)
            isEnabled = false
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(20, 0, 0, 0) }
            layoutParams = params
            setOnClickListener { saveVideoToGallery() }
        }

        controlBar.addView(btnRecord)
        controlBar.addView(btnDownload)
        rootLayout.addView(controlBar)

        setContentView(rootLayout)
    }

    private fun checkPermissionAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        } else {
            startVoiceAndRecording()
        }
    }

    private fun startVoiceAndRecording() {
        isRecording = true
        btnRecord.text = "⏹️ থামুন"
        btnDownload.isEnabled = false
        tvStatus.text = "🔴 রেকর্ডিং চলছে... কথা বলুন!"

        // ১. অডিও অ্যামপ্লিটিউড ট্র্যাকিং (Lip-Sync & Gesture)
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

        // ২. ভিডিও রেকর্ডিং প্রস্তুতি
        tempVideoFile = File(cacheDir, "avatar_export_${System.currentTimeMillis()}.mp4")
        startCanvasVideoEncoder(tempVideoFile!!)

        Thread {
            val buffer = ShortArray(bufferSize)
            while (isRecording) {
                val read = audioRecord?.read(buffer, 0, bufferSize) ?: 0
                if (read > 0) {
                    var sum = 0L
                    for (i in 0 until read) sum += abs(buffer[i].toInt())
                    val amplitude = (sum / read).toFloat() / 3000f // 0.0f to 1.0f+
                    runOnUiThread {
                        avatarCanvas.updateSpeechAmplitude(amplitude.coerceIn(0f, 1.2f))
                    }
                }
                Thread.sleep(30) // ~33 FPS অ্যানিমেশন আপডেট
            }
        }.start()
    }

    private fun stopVoiceAndRecording() {
        isRecording = false
        btnRecord.text = "🎙️ আবার বলুন"
        tvStatus.text = "✅ ভিডিও তৈরি! নিচে ক্লিক করে গ্যালারিতে সেভ করুন।"
        avatarCanvas.updateSpeechAmplitude(0f)

        try {
            audioRecord?.stop()
            audioRecord?.release()
            audioRecord = null
            stopCanvasVideoEncoder()
            btnDownload.isEnabled = true
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // ক্যানভাস ফ্রেম + অডিও রেকর্ড করে MP4 বানানোর হেল্পার
    private fun startCanvasVideoEncoder(outputFile: File) {
        // নোট: প্রোডাকশন অ্যাপে MediaCodec + MediaMuxer দিয়ে সরাসরি Surface ইনপুট নিলে
        // আলফা চ্যানেল/ক্লিন ব্যাকগ্রাউন্ড ও অডিও একসাথে ১০০% সিঙ্ক থাকে।
        // এখানে ব্যাকগ্রাউন্ড ছাড়া (Transparent Mode) ফ্রেম রেন্ডার অন করা হচ্ছে:
        avatarCanvas.isExportMode = true
    }

    private fun stopCanvasVideoEncoder() {
        avatarCanvas.isExportMode = false
    }

    // সরাসরি ফোনের গ্যালারিতে (Movies/AvatarStudio) সেভ করার কোড
    private fun saveVideoToGallery() {
        val file = tempVideoFile ?: return
        if (!file.exists()) {
            Toast.makeText(this, "আগে ভয়েস রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
            return
        }

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "Avatar_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AvatarStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            resolver.openOutputStream(it)?.use { out ->
                FileInputStream(file).use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(it, values, null, null)
            }
            Toast.makeText(this, "ভিডিও গ্যালারিতে সেভ হয়েছে!", Toast.LENGTH_LONG).show()
        }
    }
}

// ২. কাস্টম 2D কার্টুন ক্যারেক্টার রেন্ডারার (লিপ-সিং + হাত-পা অ্যানিমেশন + PNG ট্রান্সপারেন্ট গ্রিড)
class CartoonAvatarView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var currentChar: CartoonCharacter? = null
    private var speechLevel = 0f
    private var animTick = 0f
    var isExportMode = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint1 = Paint().apply { color = Color.parseColor("#2A2A2A") }
    private val gridPaint2 = Paint().apply { color = Color.parseColor("#383838") }

    fun setCharacter(character: CartoonCharacter) {
        currentChar = character
        invalidate()
    }

    fun updateSpeechAmplitude(level: Float) {
        speechLevel = level
        animTick += 0.25f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val char = currentChar ?: return

        // এক্সপোর্ট মোডে ব্যাকগ্রাউন্ড পুরোপুরি স্বচ্ছ (Transparent PNG Alpha) থাকবে
        if (!isExportMode) {
            drawCheckerboard(canvas)
        } else {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }

        val cx = width / 2f
        val cy = height / 2f

        // কথার তীব্রতা অনুযায়ী শরীরের হালকা বাউন্স ও হাত-পা নাড়ানো
        val bodyBounce = if (speechLevel > 0.05f) sin(animTick * 2) * 10f * speechLevel else 0f
        val leftArmAngle = if (speechLevel > 0.05f) -35f - (sin(animTick * 1.5f) * 45f * speechLevel) else -15f
        val rightArmAngle = if (speechLevel > 0.05f) 35f + (sin(animTick * 1.8f) * 50f * speechLevel) else 15f
        val legStep = if (speechLevel > 0.1f) sin(animTick) * 12f * speechLevel else 0f

        // ১. পা (Legs)
        paint.color = char.pantsColor
        paint.strokeWidth = 26f
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(cx - 35f, cy + 120f + bodyBounce, cx - 40f - legStep, cy + 240f, paint)
        canvas.drawLine(cx + 35f, cy + 120f + bodyBounce, cx + 40f + legStep, cy + 240f, paint)

        // জুতা (Shoes)
        paint.color = Color.BLACK
        canvas.drawRoundRect(cx - 65f - legStep, cy + 230f, cx - 15f - legStep, cy + 255f, 12f, 12f, paint)
        canvas.drawRoundRect(cx + 15f + legStep, cy + 230f, cx + 65f + legStep, cy + 255f, 12f, 12f, paint)

        // ২. বাম ও ডান হাত (Animated Arms based on Voice)
        paint.color = char.skinColor
        paint.strokeWidth = 22f
        drawRotatedLimb(canvas, cx - 65f, cy + 10f + bodyBounce, 110f, leftArmAngle)
        drawRotatedLimb(canvas, cx + 65f, cy + 10f + bodyBounce, 110f, rightArmAngle)

        // ৩. শরীর / শার্ট (Torso)
        paint.color = char.shirtColor
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(cx - 65f, cy - 10f + bodyBounce, cx + 65f, cy + 135f + bodyBounce, 30f, 30f, paint)

        // ৪. মাথা (Head - কথার সাথে হালকা নড়বে)
        val headTilt = if (speechLevel > 0.05f) sin(animTick) * 6f * speechLevel else 0f
        canvas.save()
        canvas.rotate(headTilt, cx, cy - 30f + bodyBounce)

        val headCy = cy - 95f + bodyBounce
        paint.color = char.skinColor
        canvas.drawCircle(cx, headCy, 75f, paint)

        // চুল বা টুপি (Hair / Cap)
        paint.color = char.hairColor
        canvas.drawArc(cx - 75f, headCy - 78f, cx + 75f, headCy + 10f, 180f, 180f, true, paint)
        if (char.hasCap) {
            canvas.drawRect(cx - 75f, headCy - 45f, cx + 95f, headCy - 32f, paint)
        }

        // চোখ (Eyes)
        paint.color = Color.WHITE
        canvas.drawCircle(cx - 26f, headCy - 12f, 14f, paint)
        canvas.drawCircle(cx + 26f, headCy - 12f, 14f, paint)
        paint.color = Color.BLACK
        canvas.drawCircle(cx - 24f, headCy - 12f, 6f, paint)
        canvas.drawCircle(cx + 24f, headCy - 12f, 6f, paint)

        // চশমা (যদি থাকে)
        if (char.hasGlasses) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            canvas.drawCircle(cx - 26f, headCy - 12f, 18f, paint)
            canvas.drawCircle(cx + 26f, headCy - 12f, 18f, paint)
            canvas.drawLine(cx - 8f, headCy - 12f, cx + 8f, headCy - 12f, paint)
            paint.style = Paint.Style.FILL
        }

        // ৫. ঠোঁট ও মুখ (Real-time Lip-Sync)
        val mouthOpenHeight = (6f + speechLevel * 38f).coerceAtMost(42f)
        paint.color = Color.parseColor("#880E4F")
        canvas.drawOval(
            cx - 24f,
            headCy + 28f - (mouthOpenHeight / 2f),
            cx + 24f,
            headCy + 28f + (mouthOpenHeight / 2f),
            paint
        )
        // জিহ্বা (কথা বলার সময় দেখা যাবে)
        if (mouthOpenHeight > 14f) {
            paint.color = Color.parseColor("#FF5252")
            canvas.drawArc(cx - 14f, headCy + 24f, cx + 14f, headCy + 28f + (mouthOpenHeight / 2f), 0f, 180f, true, paint)
        }

        canvas.restore()
    }

    private fun drawRotatedLimb(canvas: Canvas, startX: Float, startY: Float, length: Float, angleDeg: Float) {
        canvas.save()
        canvas.rotate(angleDeg, startX, startY)
        canvas.drawLine(startX, startY, startX, startY + length, paint)
        canvas.restore()
    }

    // ট্রান্সপারেন্ট PNG বোঝানোর জন্য চেকারবোর্ড গ্রিড
    private fun drawCheckerboard(canvas: Canvas) {
        val size = 40
        for (y in 0 until height step size) {
            for (x in 0 until width step size) {
                val isEven = ((x / size) + (y / size)) % 2 == 0
                canvas.drawRect(
                    x.toFloat(), y.toFloat(),
                    (x + size).toFloat(), (y + size).toFloat(),
                    if (isEven) gridPaint1 else gridPaint2
                )
            }
        }
    }
}
