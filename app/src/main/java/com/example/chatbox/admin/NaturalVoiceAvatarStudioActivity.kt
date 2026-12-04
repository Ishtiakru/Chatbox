package com.example.chatbox.admin

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.media.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.AttributeSet
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object NaturalStudioLauncher {
    fun open(context: Context) {
        context.startActivity(Intent(context, NaturalVoiceAvatarStudioActivity::class.java))
    }
}

data class NaturalCharProfile(
    val id: String,
    val name: String,
    val isFemale: Boolean,
    val hasGlasses: Boolean,
    val hasBeard: Boolean,
    val skin: Int,
    val hair: Int,
    val shirt: Int,
    val pants: Int
)

data class NaturalOutfit(
    val title: String,
    val top: Int,
    val bottom: Int,
    val hasTieOrVest: Boolean = false
)

// নিজের ভয়েসকে ন্যাচারালভাবে রূপান্তর করার প্রিসেট (রোবটিক TTS নয়)
data class NaturalVoiceStyle(
    val label: String,
    val pitchFactor: Float, // 1.0f = নিজের আসল কণ্ঠ
    val tempoFactor: Float  // 1.0f = স্বাভাবিক গতি
)

enum class StudioDrawer { CHARACTER, VOICE, CLOTHS }
enum class LipShape { SMILE, TEETH, OPEN, ROUND_O, CLOSED_M }
enum class ActionPose { IDLE, HIPS, SHRUG, WALK_BAG }

class NaturalVoiceAvatarStudioActivity : ComponentActivity() {

    private lateinit var boardView: NaturalBoardCanvasView
    private lateinit var statusTv: TextView
    private lateinit var drawerScroll: HorizontalScrollView
    private lateinit var drawerRow: LinearLayout
    private lateinit var etPrompt: EditText
    private lateinit var btnRecord: Button
    private lateinit var btnPreviewVoice: Button
    private lateinit var btnBgTrack: Button
    private lateinit var btnExportMp4: Button
    private lateinit var btnSavePng: Button

    private var activeDrawer: StudioDrawer? = null
    private var selectedVoice = NaturalVoiceStyle("নিজের কণ্ঠ (Natural)", 1.00f, 1.00f)
    private var selectedOutfit = NaturalOutfit("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)

    private var isRecording = false
    private var mediaRecorder: MediaRecorder? = null
    private var levelRecord: AudioRecord? = null
    private var previewPlayer: MediaPlayer? = null

    private var rawVoiceFile: File? = null
    private var bgMusicFile: File? = null

    private val REQUEST_PICK_MUSIC = 721

    private val characters = listOf(
        NaturalCharProfile("c1", "সজীব", false, hasGlasses = true, hasBeard = false,
            skin = Color.parseColor("#F5CBA7"), hair = Color.parseColor("#4E342E"),
            shirt = Color.parseColor("#F5F5F5"), pants = Color.parseColor("#37474F")),
        NaturalCharProfile("c2", "জহির", false, hasGlasses = false, hasBeard = false,
            skin = Color.parseColor("#E0AC69"), hair = Color.parseColor("#212121"),
            shirt = Color.parseColor("#E53935"), pants = Color.parseColor("#1E88E5")),
        NaturalCharProfile("c3", "সায়রা", true, hasGlasses = true, hasBeard = false,
            skin = Color.parseColor("#FAD7A0"), hair = Color.parseColor("#212121"),
            shirt = Color.parseColor("#CFD8DC"), pants = Color.parseColor("#263238")),
        NaturalCharProfile("c4", "রেড ভেস্ট", false, hasGlasses = true, hasBeard = false,
            skin = Color.parseColor("#F5CBA7"), hair = Color.parseColor("#2C2C2C"),
            shirt = Color.parseColor("#C62828"), pants = Color.parseColor("#1A237E")),
        NaturalCharProfile("c5", "হুডি গার্ল", true, hasGlasses = false, hasBeard = false,
            skin = Color.parseColor("#FAD7A0"), hair = Color.parseColor("#4E342E"),
            shirt = Color.parseColor("#FAFAFA"), pants = Color.parseColor("#455A64")),
        NaturalCharProfile("c6", "দাড়িওয়ালা ভাই", false, hasGlasses = false, hasBeard = true,
            skin = Color.parseColor("#F5CBA7"), hair = Color.parseColor("#3E2723"),
            shirt = Color.parseColor("#D86A42"), pants = Color.parseColor("#3E2723")),
        NaturalCharProfile("c7", "অফিস টাই", false, hasGlasses = false, hasBeard = true,
            skin = Color.parseColor("#E0AC69"), hair = Color.parseColor("#212121"),
            shirt = Color.parseColor("#FBE9E7"), pants = Color.parseColor("#37474F")),
        NaturalCharProfile("c8", "দাদুভাই", false, hasGlasses = true, hasBeard = true,
            skin = Color.parseColor("#EDBB99"), hair = Color.LTGRAY,
            shirt = Color.parseColor("#ECEFF1"), pants = Color.parseColor("#455A64"))
    )

    private val voiceStyles = listOf(
        NaturalVoiceStyle("নিজের কণ্ঠ", 1.00f, 1.00f),
        NaturalVoiceStyle("ছেলে কণ্ঠ", 1.08f, 1.02f),
        NaturalVoiceStyle("মেয়ে কণ্ঠ", 1.18f, 1.02f),
        NaturalVoiceStyle("শিশু/কার্টুন", 1.28f, 1.06f),
        NaturalVoiceStyle("দাদু কণ্ঠ", 0.86f, 0.92f)
    )

    private val outfits = listOf(
        NaturalOutfit("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false),
        NaturalOutfit("রেড সোয়েটার", Color.parseColor("#C62828"), Color.parseColor("#1A237E"), true),
        NaturalOutfit("অরেঞ্জ পোলো", Color.parseColor("#D86A42"), Color.parseColor("#3E2723"), false),
        NaturalOutfit("অফিস টাই", Color.parseColor("#ECEFF1"), Color.parseColor("#263238"), true),
        NaturalOutfit("হুডি স্টাইল", Color.parseColor("#FFFFFF"), Color.parseColor("#455A64"), false),
        NaturalOutfit("ব্লু ক্যাজুয়াল", Color.parseColor("#1E88E5"), Color.parseColor("#212121"), false)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101015"))
            setPadding(14, 76, 14, 14)
        }

        // ১. মেনু বার (Character Bar | Voice Bar | Cloths Bar)
        val menuBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        menuBar.addView(makeTopTab("👤 Character Bar") { toggleDrawer(StudioDrawer.CHARACTER) })
        menuBar.addView(makeTopTab("🎙️ Voice Bar") { toggleDrawer(StudioDrawer.VOICE) })
        menuBar.addView(makeTopTab("👕 Cloths Bar") { toggleDrawer(StudioDrawer.CLOTHS) })
        root.addView(menuBar)

        // ২. সাব-মেনু অপশন ড্রয়ার
        drawerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, 6, 0, 4)
        }
        drawerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        drawerScroll.addView(drawerRow)
        root.addView(drawerScroll)

        // ৩. স্ট্যাটাস বার
        statusTv = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#80CBC4"))
            textSize = 11f
            setBackgroundColor(Color.parseColor("#1A1A22"))
            setPadding(12, 8, 12, 8)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 6, 0, 6) }
            layoutParams = lp
        }
        updateStatus("ভয়েস রেকর্ড করে বা প্রম্পট লিখে অ্যানিমেট করুন")
        root.addView(statusTv)

        // ৪. Main Editing Board
        boardView = NaturalBoardCanvasView(this).apply {
            setProfile(characters[0])
            setOutfit(selectedOutfit)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(boardView)

        // ৫. অ্যাকশন প্রম্পট বক্স + অ্যাকশন প্লে বাটন
        val promptRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 8, 0, 6)
        }
        etPrompt = EditText(this).apply {
            hint = "যেমন: সজীব ব্যাগ নিয়ে হাঁটছে"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 13f
            setBackgroundColor(Color.parseColor("#1E1E28"))
            setPadding(14, 12, 14, 12)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnApplyPrompt = Button(this).apply {
            text = "🚶 অ্যাকশন"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { applyPromptOnly() }
        }
        promptRow.addView(etPrompt)
        promptRow.addView(btnApplyPrompt)
        root.addView(promptRow)

        // ৬. নিজের ভয়েস রেকর্ড, প্রিভিউ ও ব্যাকগ্রাউন্ড মিউজিক বার
        val voiceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 6)
        }
        btnRecord = Button(this).apply {
            text = "🎙️ রেকর্ড"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!isRecording) startMicRecording() else stopMicRecording() }
        }
        btnPreviewVoice = Button(this).apply {
            text = "▶️ প্রিভিউ"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#00897B"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(6, 0, 6, 0) }
            setOnClickListener { playRecordedVoicePreview() }
        }
        btnBgTrack = Button(this).apply {
            text = "🎵 BG মিউজিক"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#5E35B1"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { pickMusicFile() }
        }
        voiceRow.addView(btnRecord)
        voiceRow.addView(btnPreviewVoice)
        voiceRow.addView(btnBgTrack)
        root.addView(voiceRow)

        // ৭. গ্যালারিতে MP4 ভিডিও ও PNG সেভ বাটন
        val exportRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnExportMp4 = Button(this).apply {
            text = "⬇️ সেভ ভিডিও (.MP4)"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
            setOnClickListener { exportNaturalMp4() }
        }
        btnSavePng = Button(this).apply {
            text = "🖼️ সেভ PNG"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#455A64"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f)
                .apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { savePngToGallery() }
        }
        exportRow.addView(btnExportMp4)
        exportRow.addView(btnSavePng)
        root.addView(exportRow)

        setContentView(root)
    }

    // ক্লাসিক startActivityForResult প্যাটার্ন (Fragment 1.3.0+ এর জন্য registerForActivityResult এর পরিবর্তে)
    fun pickMusicFile() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            }
            startActivityForResult(intent, REQUEST_PICK_MUSIC)
        } catch (_: Exception) {}
    }

    private fun makeTopTab(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 11f
        minHeight = 0
        minimumHeight = 0
        setPadding(8, 9, 8, 9)
        setBackgroundColor(Color.parseColor("#262634"))
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { setMargins(3, 0, 3, 0) }
        setOnClickListener { onClick() }
    }

    private fun toggleDrawer(mode: StudioDrawer) {
        if (activeDrawer == mode && drawerScroll.visibility == View.VISIBLE) {
            drawerScroll.visibility = View.GONE
            activeDrawer = null
            return
        }
        activeDrawer = mode
        drawerRow.removeAllViews()
        drawerScroll.visibility = View.VISIBLE

        when (mode) {
            StudioDrawer.CHARACTER -> {
                characters.forEach { ch ->
                    drawerRow.addView(makeChip(ch.name) {
                        boardView.setProfile(ch)
                        updateStatus("ক্যারেক্টার: ${ch.name}")
                    })
                }
            }
            StudioDrawer.VOICE -> {
                voiceStyles.forEach { vs ->
                    drawerRow.addView(makeChip(vs.label) {
                        selectedVoice = vs
                        updateStatus("ভয়েস স্টাইল: ${vs.label}")
                    })
                }
            }
            StudioDrawer.CLOTHS -> {
                outfits.forEach { out ->
                    drawerRow.addView(makeChip(out.title) {
                        selectedOutfit = out
                        boardView.setOutfit(out)
                        updateStatus("ড্রেস: ${out.title}")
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
        setPadding(16, 7, 16, 7)
        setBackgroundColor(Color.parseColor("#323246"))
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 8, 0) }
        setOnClickListener { onClick() }
    }

    private fun updateStatus(note: String) {
        val cName = boardView.currentProfile?.name ?: "None"
        val recTag = if (rawVoiceFile != null) "ভয়েস রেডি" else "ভয়েস নেই"
        statusTv.text = "$note | $cName | ${selectedVoice.label} | $recTag"
    }

    private fun applyPromptOnly() {
        val raw = etPrompt.text.toString().trim()
        val prompt = if (raw.isEmpty()) "সজীব ব্যাগ নিয়ে হাঁটছে" else raw

        characters.firstOrNull { prompt.contains(it.name) }?.let { matched ->
            boardView.setProfile(matched)
        }

        val hasBag = prompt.contains("ব্যাগ") || prompt.contains("bag", ignoreCase = true)
        val isWalking = prompt.contains("হাঁট") || prompt.contains("চল") || prompt.contains("walk", ignoreCase = true) || hasBag
        val pose = when {
            hasBag && isWalking -> ActionPose.WALK_BAG
            prompt.contains("?") || prompt.contains("কি") -> ActionPose.SHRUG
            else -> ActionPose.HIPS
        }

        boardView.triggerPose(hasBag = hasBag, isWalking = isWalking, pose = pose, durationMs = 4500L)
        updateStatus("অ্যাকশন: ${if (hasBag) "ব্যাগ " else ""}${if (isWalking) "হাঁটছে" else "পোজ"}")
    }

    private fun startMicRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 701)
            return
        }
        stopPreview()
        isRecording = true
        btnRecord.text = "⏹️ থামুন"

        val outFile = File(cacheDir, "natural_voice_${System.currentTimeMillis()}.m4a")
        rawVoiceFile = outFile

        mediaRecorder = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
        levelRecord = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf).apply {
            startRecording()
        }

        updateStatus("নিজের ভয়েস রেকর্ড হচ্ছে...")
        Thread {
            val buf = ShortArray(minBuf)
            while (isRecording) {
                val n = levelRecord?.read(buf, 0, minBuf) ?: 0
                if (n > 0) {
                    var sum = 0L
                    for (i in 0 until n) sum += abs(buf[i].toInt())
                    val amp = ((sum / n) / 2400f).coerceIn(0f, 1.2f)
                    val shape = when {
                        amp < 0.08f -> LipShape.SMILE
                        amp < 0.30f -> LipShape.CLOSED_M
                        amp < 0.60f -> LipShape.TEETH
                        amp < 0.85f -> LipShape.OPEN
                        else -> LipShape.ROUND_O
                    }
                    runOnUiThread { boardView.setLipLevel(amp, shape) }
                }
                Thread.sleep(30)
            }
        }.start()
    }

    private fun stopMicRecording() {
        isRecording = false
        btnRecord.text = "🎙️ রেকর্ড"
        boardView.setLipLevel(0f, LipShape.SMILE)
        try { mediaRecorder?.stop(); mediaRecorder?.release() } catch (_: Exception) {}
        mediaRecorder = null
        try { levelRecord?.stop(); levelRecord?.release() } catch (_: Exception) {}
        levelRecord = null
        updateStatus("ভয়েস রেকর্ড সম্পন্ন হয়েছে")
    }

    private fun playRecordedVoicePreview() {
        val file = rawVoiceFile
        if (file == null || !file.exists()) {
            Toast.makeText(this, "আগে '🎙️ রেকর্ড' চেপে নিজের ভয়েস রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
            return
        }
        stopPreview()
        applyPromptOnly()
        previewPlayer = MediaPlayer().apply {
            setDataSource(file.absolutePath)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                playbackParams = PlaybackParams()
                    .setPitch(selectedVoice.pitchFactor)
                    .setSpeed(selectedVoice.tempoFactor)
            }
            setOnCompletionListener {
                boardView.setLipLevel(0f, LipShape.SMILE)
                updateStatus("প্রিভিউ শেষ")
            }
            prepare()
            start()
        }
        updateStatus("প্রিভিউ চলছে (${selectedVoice.label})")
    }

    private fun stopPreview() {
        try {
            previewPlayer?.stop()
            previewPlayer?.release()
        } catch (_: Exception) {}
        previewPlayer = null
    }

    private fun exportNaturalMp4() {
        if (isRecording) stopMicRecording()
        stopPreview()

        val hasVoice = rawVoiceFile != null && rawVoiceFile!!.exists() && rawVoiceFile!!.length() > 200L
        val hasBg = bgMusicFile != null && bgMusicFile!!.exists() && bgMusicFile!!.length() > 200L

        if (!hasVoice && !hasBg) {
            Toast.makeText(this, "আগে নিজের ভয়েস রেকর্ড করুন বা BG মিউজিক যোগ করুন!", Toast.LENGTH_SHORT).show()
            return
        }

        applyPromptOnly()
        btnExportMp4.isEnabled = false
        updateStatus("ন্যাচারাল ভয়েসসহ MP4 তৈরি হচ্ছে...")

        Thread {
            val mixedWav = File(cacheDir, "natural_mix_${System.currentTimeMillis()}.wav")
            val mixedM4a = File(cacheDir, "natural_aac_${System.currentTimeMillis()}.m4a")

            NaturalAudioProcessor.mixAndStyle(
                voiceFile = if (hasVoice) rawVoiceFile else null,
                bgFile = if (hasBg) bgMusicFile else null,
                outWav = mixedWav,
                pitchFactor = selectedVoice.pitchFactor,
                tempoFactor = selectedVoice.tempoFactor
            )

            val audioReady = if (NaturalAudioProcessor.encodeWavToAac(mixedWav, mixedM4a)) mixedM4a else rawVoiceFile

            val durationMs = if (audioReady != null && audioReady.exists()) {
                val mp = MediaPlayer()
                try {
                    mp.setDataSource(audioReady.absolutePath)
                    mp.prepare()
                    mp.duration.coerceAtLeast(1500)
                } catch (_: Exception) {
                    3000
                } finally {
                    mp.release()
                }
            } else {
                3000
            }

            val outMp4 = File(cacheDir, "avatar_natural_${System.currentTimeMillis()}.mp4")
            val ok = BoardMp4Exporter.render(boardView, audioReady, outMp4, durationMs)

            runOnUiThread {
                btnExportMp4.isEnabled = true
                if (ok && outMp4.exists() && outMp4.length() > 1000L) {
                    saveToGallery(outMp4, "video/mp4", Environment.DIRECTORY_MOVIES + "/AvatarStudio", MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                    updateStatus("MP4 গ্যালারিতে সেভ হয়েছে")
                } else {
                    updateStatus("MP4 তৈরি করা যায়নি")
                }
            }
        }.start()
    }

    private fun savePngToGallery() {
        val w = boardView.width
        val h = boardView.height
        if (w <= 0 || h <= 0) return

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        boardView.draw(Canvas(bmp))
        val tmp = File(cacheDir, "board_snap_${System.currentTimeMillis()}.png")
        FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        saveToGallery(tmp, "image/png", Environment.DIRECTORY_PICTURES + "/AvatarStudio", MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        updateStatus("PNG গ্যালারিতে সেভ হয়েছে")
    }

    private fun saveToGallery(file: File, mime: String, relPath: String, targetCollection: Uri) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(targetCollection, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out ->
            FileInputStream(file).use { ins -> ins.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        }
        Toast.makeText(this, "সেভ হয়েছে: ${file.name}", Toast.LENGTH_LONG).show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_MUSIC && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val out = File(cacheDir, "bg_audio_${System.currentTimeMillis()}.m4a")
            contentResolver.openInputStream(uri)?.use { ins ->
                out.outputStream().use { outs -> ins.copyTo(outs) }
            }
            bgMusicFile = out
            updateStatus("BG মিউজিক যুক্ত হয়েছে")
        }
    }

    override fun onDestroy() {
        if (isRecording) stopMicRecording()
        stopPreview()
        super.onDestroy()
    }
}

object NaturalAudioProcessor {
    fun mixAndStyle(
        voiceFile: File?,
        bgFile: File?,
        outWav: File,
        pitchFactor: Float,
        tempoFactor: Float
    ): File {
        val sampleRate = 44100
        val rawVoice = voiceFile?.let { decodeMonoPcm(it, sampleRate) } ?: ShortArray(0)
        val styledVoice = if (rawVoice.isNotEmpty()) {
            applyNaturalShift(rawVoice, pitchFactor, tempoFactor)
        } else {
            ShortArray(sampleRate * 3)
        }
        val bgPcm = bgFile?.let { decodeMonoPcm(it, sampleRate) }

        val outLen = styledVoice.size.coerceAtLeast(sampleRate * 2)
        val mixed = ShortArray(outLen)
        for (i in 0 until outLen) {
            val vVal = if (i < styledVoice.size) styledVoice[i] * 1.15f else 0f
            val bVal = if (bgPcm != null && bgPcm.isNotEmpty()) bgPcm[i % bgPcm.size] * 0.20f else 0f
            mixed[i] = (vVal + bVal).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        writeWavFile(outWav, mixed, sampleRate)
        return outWav
    }

    private fun applyNaturalShift(src: ShortArray, pitchFactor: Float, tempoFactor: Float): ShortArray {
        val p = pitchFactor.coerceIn(0.82f, 1.32f)
        val t = tempoFactor.coerceIn(0.88f, 1.15f)
        if (abs(p - 1.0f) < 0.02f && abs(t - 1.0f) < 0.02f) return src

        val ratio = (p * t).toDouble()
        val outLen = (src.size / ratio).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        for (i in 0 until outLen) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, src.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, src.lastIndex)
            val frac = (pos - idx0).toFloat()
            val sample = src[idx0] * (1f - frac) + src[idx1] * frac
            out[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun encodeWavToAac(wavFile: File, m4aFile: File): Boolean {
        return try {
            val all = wavFile.readBytes()
            if (all.size <= 44) return false
            val rate = ByteBuffer.wrap(all, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 48000)
            val pcm = all.copyOfRange(44, all.size)

            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            val muxer = MediaMuxer(m4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1
            var started = false
            val info = MediaCodec.BufferInfo()
            var offset = 0
            var ptsUs = 0L
            var eosSent = false

            while (true) {
                if (!eosSent) {
                    val inIdx = encoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = encoder.getInputBuffer(inIdx)!!
                        buf.clear()
                        if (offset >= pcm.size) {
                            encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosSent = true
                        } else {
                            val size = minOf(buf.capacity(), pcm.size - offset)
                            buf.put(pcm, offset, size)
                            encoder.queueInputBuffer(inIdx, 0, size, ptsUs, 0)
                            offset += size
                            ptsUs += ((size / 2) * 1_000_000L) / rate
                        }
                    }
                }
                val outIdx = encoder.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                    started = true
                } else if (outIdx >= 0) {
                    val ob = encoder.getOutputBuffer(outIdx)!!
                    if (info.size > 0 && started) {
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        muxer.writeSampleData(track, ob, info)
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
            encoder.stop(); encoder.release()
            if (started) muxer.stop()
            muxer.release()
            m4aFile.exists() && m4aFile.length() > 100L
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeMonoPcm(file: File, targetRate: Int): ShortArray {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        val outStream = ByteArrayOutputStream()
        var srcRate = targetRate
        var srcCh = 1
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    trackIdx = i; format = f; break
                }
            }
            if (trackIdx < 0 || format == null) return ShortArray(0)
            srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE, targetRate)
            srcCh = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT, 1)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0)
            extractor.selectTrack(trackIdx)
            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            val info = MediaCodec.BufferInfo()
            var inDone = false; var outDone = false
            while (!outDone) {
                if (!inDone) {
                    val iIdx = decoder.dequeueInputBuffer(10_000)
                    if (iIdx >= 0) {
                        val b = decoder.getInputBuffer(iIdx)!!
                        val sz = extractor.readSampleData(b, 0)
                        if (sz < 0) {
                            decoder.queueInputBuffer(iIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            decoder.queueInputBuffer(iIdx, 0, sz, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val oIdx = decoder.dequeueOutputBuffer(info, 10_000)
                if (oIdx >= 0) {
                    val ob = decoder.getOutputBuffer(oIdx)!!
                    if (info.size > 0) {
                        val tmp = ByteArray(info.size); ob.get(tmp); ob.clear(); outStream.write(tmp)
                    }
                    decoder.releaseOutputBuffer(oIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
        } catch (_: Exception) {
            return ShortArray(0)
        } finally {
            try { decoder?.stop(); decoder?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
        val raw = outStream.toByteArray()
        if (raw.size < 2) return ShortArray(0)
        val sb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val allShorts = ShortArray(sb.remaining()); sb.get(allShorts)
        val monoLen = allShorts.size / srcCh.coerceAtLeast(1)
        val mono = ShortArray(monoLen) { i ->
            var sum = 0
            for (c in 0 until srcCh) sum += allShorts[i * srcCh + c].toInt()
            (sum / srcCh.coerceAtLeast(1)).toShort()
        }
        if (srcRate == targetRate || mono.isEmpty()) return mono
        val ratio = srcRate.toDouble() / targetRate.toDouble()
        val rLen = (mono.size / ratio).toInt().coerceAtLeast(1)
        return ShortArray(rLen) { i -> mono[(i * ratio).toInt().coerceIn(0, mono.lastIndex)] }
    }

    private fun writeWavFile(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataBytes = pcm.size * 2
        val header = ByteArray(44)
        val byteRate = sampleRate * 2
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        putLe32(header, 4, 36 + dataBytes)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        putLe32(header, 16, 16); putLe16(header, 20, 1); putLe16(header, 22, 1)
        putLe32(header, 24, sampleRate); putLe32(header, 28, byteRate)
        putLe16(header, 32, 2); putLe16(header, 34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        putLe32(header, 40, dataBytes)
        val buf = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) buf.putShort(s)
        FileOutputStream(file).use { it.write(header); it.write(buf.array()) }
    }

    private fun putLe32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte(); b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun putLe16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }
}

object BoardMp4Exporter {
    fun render(
        view: NaturalBoardCanvasView,
        audioFile: File?,
        outMp4: File,
        durationMs: Int,
        w: Int = 720,
        h: Int = 1280,
        fps: Int = 24
    ): Boolean {
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var surface: Surface? = null
        var extractor: MediaExtractor? = null
        return try {
            val vFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(vFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = createInputSurface()
                start()
            }
            muxer = MediaMuxer(outMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var aFmt: MediaFormat? = null
            var srcAudioTrack = -1
            if (audioFile != null && audioFile.exists()) {
                extractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                        srcAudioTrack = i; aFmt = f; break
                    }
                }
            }

            var vTrack = -1; var aTrack = -1; var started = false
            val info = MediaCodec.BufferInfo()
            val totalFrames = ((durationMs / 1000f) * fps).toInt().coerceAtLeast(24)
            val shapes = LipShape.entries

            for (fIdx in 0 until totalFrames) {
                val amp = abs(sin(fIdx * 0.42f)).coerceAtLeast(0.25f)
                val shape = shapes[fIdx % shapes.size]
                val latch = CountDownLatch(1)
                val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(360), view.height.coerceAtLeast(640), Bitmap.Config.ARGB_8888)
                view.post {
                    view.setLipLevel(amp, shape)
                    view.draw(Canvas(bmp))
                    latch.countDown()
                }
                latch.await(250, TimeUnit.MILLISECONDS)

                val s = surface ?: break
                val sc = s.lockCanvas(null)
                try {
                    sc.drawColor(Color.BLACK)
                    val scale = minOf(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
                    val dw = bmp.width * scale; val dh = bmp.height * scale
                    sc.drawBitmap(bmp, null, RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), null)
                } finally {
                    s.unlockCanvasAndPost(sc)
                    bmp.recycle()
                }

                while (true) {
                    val st = encoder.dequeueOutputBuffer(info, 5_000)
                    if (st == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !started) {
                        vTrack = muxer.addTrack(encoder.outputFormat)
                        if (aFmt != null) aTrack = muxer.addTrack(aFmt)
                        muxer.start(); started = true
                    } else if (st >= 0) {
                        val b = encoder.getOutputBuffer(st)!!
                        if (info.size > 0 && started) {
                            b.position(info.offset); b.limit(info.offset + info.size)
                            muxer.writeSampleData(vTrack, b, info)
                        }
                        encoder.releaseOutputBuffer(st, false)
                    } else break
                }
                Thread.sleep((1000L / fps).coerceAtLeast(25L))
            }

            encoder.signalEndOfInputStream()
            while (true) {
                val st = encoder.dequeueOutputBuffer(info, 10_000)
                if (st >= 0) {
                    val b = encoder.getOutputBuffer(st)!!
                    if (info.size > 0 && started) {
                        b.position(info.offset); b.limit(info.offset + info.size)
                        muxer.writeSampleData(vTrack, b, info)
                    }
                    encoder.releaseOutputBuffer(st, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else break
            }

            if (started && extractor != null && srcAudioTrack >= 0 && aTrack >= 0) {
                extractor.selectTrack(srcAudioTrack)
                val ab = ByteBuffer.allocate(256 * 1024)
                val ai = MediaCodec.BufferInfo()
                while (true) {
                    val sz = extractor.readSampleData(ab, 0)
                    if (sz < 0) break
                    ai.offset = 0; ai.size = sz
                    ai.presentationTimeUs = extractor.sampleTime; ai.flags = extractor.sampleFlags
                    muxer.writeSampleData(aTrack, ab, ai)
                    extractor.advance()
                }
            }
            view.post { view.setLipLevel(0f, LipShape.SMILE) }
            true
        } catch (_: Exception) {
            false
        } finally {
            try { extractor?.release() } catch (_: Exception) {}
            try { encoder?.stop(); encoder?.release() } catch (_: Exception) {}
            try { surface?.release() } catch (_: Exception) {}
            try { muxer?.stop(); muxer?.release() } catch (_: Exception) {}
        }
    }
}

class NaturalBoardCanvasView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var currentProfile: NaturalCharProfile? = null
        private set
    private var outfit = NaturalOutfit("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)
    private var lipAmp = 0f
    private var lipShape = LipShape.SMILE
    private var pose = ActionPose.IDLE
    private var hasBag = false
    private var isWalking = false
    private var poseUntil = 0L
    private var tick = 0f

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
                tick += 0.22f
                if (System.currentTimeMillis() > poseUntil) {
                    isWalking = false
                    hasBag = false
                    pose = ActionPose.IDLE
                }
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setProfile(p: NaturalCharProfile) { currentProfile = p; outfit = NaturalOutfit("ডিফল্ট", p.shirt, p.pants, false); invalidate() }
    fun setOutfit(o: NaturalOutfit) { outfit = o; invalidate() }
    fun setLipLevel(amp: Float, shape: LipShape) { lipAmp = amp; lipShape = shape; invalidate() }

    fun triggerPose(hasBag: Boolean, isWalking: Boolean, pose: ActionPose, durationMs: Long) {
        this.hasBag = hasBag
        this.isWalking = isWalking
        this.pose = pose
        this.poseUntil = System.currentTimeMillis() + durationMs
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = currentProfile ?: return
        canvas.drawColor(Color.parseColor("#F7F8FA"))

        val active = System.currentTimeMillis() < poseUntil || lipAmp > 0.08f
        val wave = if (active) (if (lipAmp > 0.08f) lipAmp else 0.7f) * abs(sin(tick * 2.2f)) else 0f
        val walkSwing = if (active && isWalking) sin(tick * 1.4f) * 24f else 0f
        val bounce = wave * 12f

        val cx = width / 2f
        val groundY = height * 0.88f
        val hipY = groundY - 145f - bounce
        val shY = hipY - 135f
        val headY = shY - 88f

        stroke.color = outfit.bottom
        stroke.strokeWidth = 24f
        canvas.drawLine(cx - 32f, hipY, cx - 36f + walkSwing, groundY - 22f, stroke)
        canvas.drawLine(cx + 32f, hipY, cx + 36f - walkSwing, groundY - 22f, stroke)

        fill.color = Color.parseColor("#6D4C41")
        canvas.drawRoundRect(RectF(cx - 68f + walkSwing, groundY - 32f, cx - 10f + walkSwing, groundY), 14f, 14f, fill)
        canvas.drawRoundRect(RectF(cx + 10f - walkSwing, groundY - 32f, cx + 68f - walkSwing, groundY), 14f, 14f, fill)

        val rightHandX: Float
        val rightHandY: Float
        when (pose) {
            ActionPose.SHRUG -> {
                rightHandX = cx + 125f
                rightHandY = shY + 25f - wave * 25f
            }
            ActionPose.HIPS -> {
                rightHandX = cx + 68f
                rightHandY = hipY - 6f
            }
            else -> {
                rightHandX = cx + 92f
                rightHandY = shY + 72f - wave * 35f
            }
        }

        stroke.color = p.skin
        stroke.strokeWidth = 18f
        canvas.drawLine(cx - 56f, shY + 12f, cx - 94f, shY + 72f - wave * 35f, stroke)
        canvas.drawLine(cx + 56f, shY + 12f, rightHandX, rightHandY, stroke)

        fill.color = p.skin
        canvas.drawCircle(cx - 94f, shY + 72f - wave * 35f, 14f, fill)
        canvas.drawCircle(rightHandX, rightHandY, 14f, fill)

        if (hasBag) {
            fill.color = Color.parseColor("#8D6E63")
            stroke.color = Color.BLACK
            stroke.strokeWidth = 5f
            val bagRect = RectF(rightHandX - 24f, rightHandY + 12f, rightHandX + 24f, rightHandY + 62f)
            canvas.drawRoundRect(bagRect, 10f, 10f, fill)
            canvas.drawRoundRect(bagRect, 10f, 10f, stroke)
            canvas.drawArc(RectF(rightHandX - 12f, rightHandY - 2f, rightHandX + 12f, rightHandY + 20f), 180f, 180f, false, stroke)
        }

        fill.color = outfit.bottom
        canvas.drawRoundRect(RectF(cx - 54f, hipY - 24f, cx + 54f, hipY + 26f), 14f, 14f, fill)

        fill.color = outfit.top
        canvas.drawRoundRect(RectF(cx - 58f, shY, cx + 58f, hipY - 12f), 20f, 20f, fill)

        if (outfit.hasTieOrVest) {
            fill.color = Color.parseColor("#1A237E")
            canvas.drawRect(cx - 6f, shY + 12f, cx + 6f, hipY - 24f, fill)
        }

        fill.color = p.skin
        canvas.drawCircle(cx, headY, 58f, fill)

        fill.color = p.hair
        if (p.isFemale) {
            canvas.drawArc(RectF(cx - 64f, headY - 64f, cx + 64f, headY + 35f), 170f, 200f, true, fill)
        } else {
            canvas.drawArc(RectF(cx - 60f, headY - 62f, cx + 60f, headY - 6f), 180f, 180f, true, fill)
        }

        if (p.hasBeard) {
            fill.color = p.hair
            canvas.drawArc(RectF(cx - 48f, headY + 4f, cx + 48f, headY + 58f), 0f, 180f, true, fill)
        }

        val lx = if (active) cos(tick) * 4f else 2f
        fill.color = Color.WHITE
        canvas.drawCircle(cx - 20f, headY - 8f, 12f, fill)
        canvas.drawCircle(cx + 20f, headY - 8f, 12f, fill)
        fill.color = Color.BLACK
        canvas.drawCircle(cx - 20f + lx, headY - 8f, 5f, fill)
        canvas.drawCircle(cx + 20f + lx, headY - 8f, 5f, fill)

        if (p.hasGlasses) {
            stroke.color = Color.BLACK
            stroke.strokeWidth = 4f
            canvas.drawRect(RectF(cx - 34f, headY - 20f, cx - 6f, headY + 4f), stroke)
            canvas.drawRect(RectF(cx + 6f, headY - 20f, cx + 34f, headY + 4f), stroke)
            canvas.drawLine(cx - 6f, headY - 8f, cx + 6f, headY - 8f, stroke)
        }

        val mY = headY + 24f
        val mH = (6f + wave * 24f).coerceAtLeast(6f)
        when (lipShape) {
            LipShape.CLOSED_M -> {
                stroke.color = Color.BLACK; stroke.strokeWidth = 4f
                canvas.drawLine(cx - 18f, mY, cx + 18f, mY, stroke)
            }
            LipShape.TEETH -> {
                fill.color = Color.WHITE
                val r = RectF(cx - 20f, mY - 8f, cx + 20f, mY + 8f)
                canvas.drawRoundRect(r, 8f, 8f, fill)
                stroke.color = Color.BLACK; stroke.strokeWidth = 3f
                canvas.drawRoundRect(r, 8f, 8f, stroke)
            }
            LipShape.ROUND_O -> {
                fill.color = Color.parseColor("#6A1B29")
                canvas.drawOval(RectF(cx - 12f, mY - 10f, cx + 12f, mY + 12f), fill)
            }
            else -> {
                fill.color = Color.parseColor("#880E4F")
                canvas.drawOval(RectF(cx - 18f, mY - mH / 2f, cx + 18f, mY + mH / 2f), fill)
            }
        }
    }
}
