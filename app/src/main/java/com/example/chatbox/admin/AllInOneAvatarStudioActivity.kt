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
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import java.util.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Admin প্যানেল থেকে এই স্টুডিও ওপেন করার হেল্পার
object StudioEntryPoint {
    fun launch(context: Context) {
        context.startActivity(Intent(context, AllInOneAvatarStudioActivity::class.java))
    }
}

data class StudioProfile(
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

data class OutfitPreset(
    val title: String,
    val top: Int,
    val bottom: Int,
    val hasTieOrVest: Boolean = false
)

data class VoiceOption(
    val title: String,
    val pitch: Float,
    val rate: Float
)

enum class DrawerMode { CHARACTER, VOICE, CLOTHS }
enum class MouthKind { SMILE, TEETH, OPEN, ROUND_O, CLOSED_M }
enum class BodyGesture { IDLE, HIPS, SHRUG, WALK_BAG }

class AllInOneAvatarStudioActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var stageView: StudioStageView
    private lateinit var statusTv: TextView
    private lateinit var drawerScroll: HorizontalScrollView
    private lateinit var drawerRow: LinearLayout
    private lateinit var etPrompt: EditText
    private lateinit var btnMic: Button
    private lateinit var btnSpeak: Button
    private lateinit var btnBgMusic: Button
    private lateinit var btnExportMp4: Button
    private lateinit var btnSavePng: Button

    private var tts: TextToSpeech? = null
    private var activeDrawer: DrawerMode? = null

    private var selectedVoice = VoiceOption("Neutral", 1.00f, 0.96f)
    private var selectedOutfit = OutfitPreset("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)

    private var isRecordingMic = false
    private var mediaRecorder: MediaRecorder? = null
    private var amplitudeRecord: AudioRecord? = null
    private var recordedVoiceFile: File? = null
    private var bgMusicFile: File? = null

    private val characters = listOf(
        StudioProfile("c1", "সজীব", false, hasGlasses = true, hasBeard = false,
            skin = Color.parseColor("#F5CBA7"), hair = Color.parseColor("#4E342E"),
            shirt = Color.parseColor("#F5F5F5"), pants = Color.parseColor("#37474F")),
        StudioProfile("c2", "জহির", false, hasGlasses = false, hasBeard = false,
            skin = Color.parseColor("#E0AC69"), hair = Color.parseColor("#212121"),
            shirt = Color.parseColor("#E53935"), pants = Color.parseColor("#1E88E5")),
        StudioProfile("c3", "সায়রা", true, hasGlasses = true, hasBeard = false,
            skin = Color.parseColor("#FAD7A0"), hair = Color.parseColor("#212121"),
            shirt = Color.parseColor("#CFD8DC"), pants = Color.parseColor("#263238")),
        StudioProfile("c4", "রেড ভেস্ট", false, hasGlasses = true, hasBeard = false,
            skin = Color.parseColor("#F5CBA7"), hair = Color.parseColor("#2C2C2C"),
            shirt = Color.parseColor("#C62828"), pants = Color.parseColor("#1A237E")),
        StudioProfile("c5", "হুডি গার্ল", true, hasGlasses = false, hasBeard = false,
            skin = Color.parseColor("#FAD7A0"), hair = Color.parseColor("#4E342E"),
            shirt = Color.parseColor("#FAFAFA"), pants = Color.parseColor("#455A64")),
        StudioProfile("c6", "দাড়িওয়ালা ভাই", false, hasGlasses = false, hasBeard = true,
            skin = Color.parseColor("#F5CBA7"), hair = Color.parseColor("#3E2723"),
            shirt = Color.parseColor("#D86A42"), pants = Color.parseColor("#3E2723")),
        StudioProfile("c7", "অফিস টাই", false, hasGlasses = false, hasBeard = true,
            skin = Color.parseColor("#E0AC69"), hair = Color.parseColor("#212121"),
            shirt = Color.parseColor("#FBE9E7"), pants = Color.parseColor("#37474F")),
        StudioProfile("c8", "দাদুভাই", false, hasGlasses = true, hasBeard = true,
            skin = Color.parseColor("#EDBB99"), hair = Color.LTGRAY,
            shirt = Color.parseColor("#ECEFF1"), pants = Color.parseColor("#455A64"))
    )

    private val voices = listOf(
        VoiceOption("Neutral", 1.00f, 0.96f),
        VoiceOption("Boy", 1.15f, 1.00f),
        VoiceOption("Girl", 1.30f, 1.02f),
        VoiceOption("দাদু", 0.72f, 0.84f),
        VoiceOption("Cartoon", 1.42f, 1.10f)
    )

    private val outfits = listOf(
        OutfitPreset("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false),
        OutfitPreset("রেড সোয়েটার", Color.parseColor("#C62828"), Color.parseColor("#1A237E"), true),
        OutfitPreset("অরেঞ্জ পোলো", Color.parseColor("#D86A42"), Color.parseColor("#3E2723"), false),
        OutfitPreset("অফিস টাই", Color.parseColor("#ECEFF1"), Color.parseColor("#263238"), true),
        OutfitPreset("হুডি স্টাইল", Color.parseColor("#FFFFFF"), Color.parseColor("#455A64"), false),
        OutfitPreset("ব্লু ক্যাজুয়াল", Color.parseColor("#1E88E5"), Color.parseColor("#212121"), false)
    )

    private val REQUEST_PICK_MUSIC = 711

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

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
        menuBar.addView(makeTopTab("👤 Character Bar") { toggleDrawer(DrawerMode.CHARACTER) })
        menuBar.addView(makeTopTab("🎙️ Voice Bar") { toggleDrawer(DrawerMode.VOICE) })
        menuBar.addView(makeTopTab("👕 Cloths Bar") { toggleDrawer(DrawerMode.CLOTHS) })
        root.addView(menuBar)

        // ২. সিলেক্ট করা মেনুর সাব-অপশন বার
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
        updateStatusBar("রেডি")
        root.addView(statusTv)

        // ৪. Main Editing Board
        stageView = StudioStageView(this).apply {
            setProfile(characters[0])
            setOutfit(selectedOutfit)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(stageView)

        // ৫. প্রম্পট / স্ক্রিপ্ট ইনপুট + বলো বাটন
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
        btnSpeak = Button(this).apply {
            text = "▶️ বলো"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { runPromptSpeechAndAction() }
        }
        promptRow.addView(etPrompt)
        promptRow.addView(btnSpeak)
        root.addView(promptRow)

        // ৬. নিজের ভয়েস + ব্যাকগ্রাউন্ড মিউজিক বার
        val mediaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 6)
        }
        btnMic = Button(this).apply {
            text = "🎙️ ভয়েস"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!isRecordingMic) startVoiceRecord() else stopVoiceRecord() }
        }
        btnBgMusic = Button(this).apply {
            text = "🎵 BG মিউজিক"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#5E35B1"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(6, 0, 6, 0) }
            setOnClickListener { pickMusicFile() }
        }
        val btnSoftBeat = Button(this).apply {
            text = "🎼 হালকা বিট"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#00796B"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                bgMusicFile = SoftMusicGenerator.createWav(File(cacheDir, "soft_beat_${System.currentTimeMillis()}.wav"), 12)
                updateStatusBar("বিল্ট-ইন হালকা বিট যুক্ত হয়েছে")
            }
        }
        mediaRow.addView(btnMic)
        mediaRow.addView(btnBgMusic)
        mediaRow.addView(btnSoftBeat)
        root.addView(mediaRow)

        // ৭. এক্সপোর্ট বার (MP4 ভিডিও + PNG ইমেজ)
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
            setOnClickListener { exportMixedMp4ToGallery() }
        }
        btnSavePng = Button(this).apply {
            text = "🖼️ সেভ PNG"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#455A64"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f)
                .apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { savePngSnapshotToGallery() }
        }
        exportRow.addView(btnExportMp4)
        exportRow.addView(btnSavePng)
        root.addView(exportRow)

        setContentView(root)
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

    private fun toggleDrawer(mode: DrawerMode) {
        if (activeDrawer == mode && drawerScroll.visibility == View.VISIBLE) {
            drawerScroll.visibility = View.GONE
            activeDrawer = null
            return
        }
        activeDrawer = mode
        drawerRow.removeAllViews()
        drawerScroll.visibility = View.VISIBLE

        when (mode) {
            DrawerMode.CHARACTER -> {
                characters.forEach { p ->
                    drawerRow.addView(makeChip(p.name) {
                        stageView.setProfile(p)
                        updateStatusBar("ক্যারেক্টার: ${p.name}")
                    })
                }
            }
            DrawerMode.VOICE -> {
                voices.forEach { v ->
                    drawerRow.addView(makeChip(v.title) {
                        selectedVoice = v
                        tts?.setPitch(v.pitch)
                        tts?.setSpeechRate(v.rate)
                        updateStatusBar("ভয়েস: ${v.title}")
                    })
                }
            }
            DrawerMode.CLOTHS -> {
                outfits.forEach { o ->
                    drawerRow.addView(makeChip(o.title) {
                        selectedOutfit = o
                        stageView.setOutfit(o)
                        updateStatusBar("ড্রেস: ${o.title}")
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

    private fun updateStatusBar(note: String) {
        val cName = stageView.currentProfile?.name ?: "None"
        val vTag = if (recordedVoiceFile != null) "নিজের ভয়েস" else selectedVoice.title
        val mTag = if (bgMusicFile != null) "BG মিউজিক ON" else "BG মিউজিক OFF"
        statusTv.text = "$note | $cName | $vTag | $mTag"
    }

    private fun runPromptSpeechAndAction() {
        val raw = etPrompt.text.toString().trim()
        val prompt = if (raw.isEmpty()) "সজীব ব্যাগ নিয়ে হাঁটছে" else raw

        // প্রম্পটে ক্যারেক্টারের নাম থাকলে অটো সিলেক্ট
        characters.firstOrNull { prompt.contains(it.name) }?.let { matched ->
            stageView.setProfile(matched)
        }

        val hasBag = prompt.contains("ব্যাগ") || prompt.contains("bag", ignoreCase = true)
        val isWalking = prompt.contains("হাঁট") || prompt.contains("চল") || prompt.contains("walk", ignoreCase = true) || hasBag
        val gesture = when {
            hasBag && isWalking -> BodyGesture.WALK_BAG
            prompt.contains("?") || prompt.contains("কি") -> BodyGesture.SHRUG
            else -> BodyGesture.HIPS
        }

        val durationMs = (prompt.length * 90L / selectedVoice.rate).toLong().coerceIn(1800L, 12000L)
        stageView.triggerPromptAction(hasBag = hasBag, isWalking = isWalking, gesture = gesture, durationMs = durationMs)

        tts?.setPitch(selectedVoice.pitch)
        tts?.setSpeechRate(selectedVoice.rate)
        tts?.speak(prompt, TextToSpeech.QUEUE_FLUSH, null, "PROMPT_LIVE")

        updateStatusBar("অ্যাকশন চলছে")
        Thread {
            for (ch in prompt) {
                val m = when (ch.lowercaseChar()) {
                    ' ', '.', ',' -> MouthKind.SMILE
                    'o', 'u', 'ও', 'উ', 'ো', 'ু' -> MouthKind.ROUND_O
                    'm', 'b', 'p', 'ম', 'ব', 'প' -> MouthKind.CLOSED_M
                    'e', 'i', 'এ', 'ই', 'ে', 'ি' -> MouthKind.TEETH
                    else -> MouthKind.OPEN
                }
                runOnUiThread { stageView.setSpeechStep(if (ch == ' ') 0.1f else 0.9f, m) }
                Thread.sleep((80f / selectedVoice.rate).toLong().coerceIn(50L, 130L))
            }
            runOnUiThread {
                stageView.setSpeechStep(0f, MouthKind.SMILE)
                updateStatusBar("কথা শেষ")
            }
        }.start()
    }

    private fun startVoiceRecord() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 601)
            return
        }
        isRecordingMic = true
        btnMic.text = "⏹️ বন্ধ"

        val outM4a = File(cacheDir, "mic_${System.currentTimeMillis()}.m4a")
        recordedVoiceFile = outM4a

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
            setOutputFile(outM4a.absolutePath)
            prepare()
            start()
        }

        val minBuf = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        amplitudeRecord = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf).apply {
            startRecording()
        }

        updateStatusBar("ভয়েস রেকর্ড হচ্ছে")
        Thread {
            val buf = ShortArray(minBuf)
            while (isRecordingMic) {
                val read = amplitudeRecord?.read(buf, 0, minBuf) ?: 0
                if (read > 0) {
                    var sum = 0L
                    for (i in 0 until read) sum += abs(buf[i].toInt())
                    val amp = ((sum / read) / 2500f).coerceIn(0f, 1.2f)
                    val m = when {
                        amp < 0.08f -> MouthKind.SMILE
                        amp < 0.30f -> MouthKind.CLOSED_M
                        amp < 0.60f -> MouthKind.TEETH
                        amp < 0.85f -> MouthKind.OPEN
                        else -> MouthKind.ROUND_O
                    }
                    runOnUiThread { stageView.setSpeechStep(amp, m) }
                }
                Thread.sleep(30)
            }
        }.start()
    }

    private fun stopVoiceRecord() {
        isRecordingMic = false
        btnMic.text = "🎙️ ভয়েস"
        stageView.setSpeechStep(0f, MouthKind.SMILE)
        try { mediaRecorder?.stop(); mediaRecorder?.release() } catch (_: Exception) {}
        mediaRecorder = null
        try { amplitudeRecord?.stop(); amplitudeRecord?.release() } catch (_: Exception) {}
        amplitudeRecord = null
        updateStatusBar("নিজের ভয়েস সেভ হয়েছে")
    }

    private fun exportMixedMp4ToGallery() {
        if (isRecordingMic) stopVoiceRecord()
        val script = etPrompt.text.toString().trim()
        val hasMic = recordedVoiceFile != null && recordedVoiceFile!!.exists() && recordedVoiceFile!!.length() > 200L
        val hasMusic = bgMusicFile != null && bgMusicFile!!.exists() && bgMusicFile!!.length() > 200L

        if (!hasMic && script.isEmpty() && !hasMusic) {
            Toast.makeText(this, "প্রম্পট লিখুন, ভয়েস রেকর্ড করুন বা মিউজিক যোগ করুন!", Toast.LENGTH_SHORT).show()
            return
        }

        btnExportMp4.isEnabled = false
        updateStatusBar("MP4 রেন্ডার হচ্ছে")

        Thread {
            // ১. ভয়েস ফাইল প্রস্তুত করা (নিজের ভয়েস বা TTS -> AAC M4A)
            val voiceAac: File? = when {
                hasMic -> recordedVoiceFile
                script.isNotEmpty() -> renderTtsToAac(script)
                else -> null
            }

            // ২. ভয়েস ও ব্যাকগ্রাউন্ড মিউজিক মিক্স করে AAC M4A তৈরি
            val mixedAac: File? = when {
                voiceAac != null && hasMusic -> {
                    val mixedWav = File(cacheDir, "mix_temp_${System.currentTimeMillis()}.wav")
                    val mixedOut = File(cacheDir, "mix_aac_${System.currentTimeMillis()}.m4a")
                    SoftMusicGenerator.mixFilesToWav(voiceAac, bgMusicFile, mixedWav, 1.15f, 0.22f)
                    if (SoftMusicGenerator.wavToAacM4a(mixedWav, mixedOut)) mixedOut else voiceAac
                }
                voiceAac != null -> voiceAac
                hasMusic -> {
                    val bgOnlyOut = File(cacheDir, "bg_only_${System.currentTimeMillis()}.m4a")
                    if (SoftMusicGenerator.wavToAacM4a(bgMusicFile!!, bgOnlyOut)) bgOnlyOut else bgMusicFile
                }
                else -> null
            }

            val durationMs = if (mixedAac != null && mixedAac.exists()) {
                val mp = MediaPlayer()
                try {
                    mp.setDataSource(mixedAac.absolutePath)
                    mp.prepare()
                    mp.duration.coerceAtLeast(1500)
                } catch (_: Exception) {
                    2500
                } finally {
                    mp.release()
                }
            } else {
                (script.length * 90).coerceIn(2000, 12000)
            }

            val finalMp4 = File(cacheDir, "studio_final_${System.currentTimeMillis()}.mp4")
            val ok = VideoAudioMuxer.encode(stageView, mixedAac, finalMp4, durationMs, script)

            runOnUiThread {
                btnExportMp4.isEnabled = true
                if (ok && finalMp4.exists() && finalMp4.length() > 1000L) {
                    saveMediaToGallery(finalMp4, "video/mp4", Environment.DIRECTORY_MOVIES + "/AvatarStudio", MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                    updateStatusBar("MP4 গ্যালারিতে সেভ হয়েছে")
                } else {
                    updateStatusBar("MP4 এক্সপোর্ট ব্যর্থ")
                }
            }
        }.start()
    }

    private fun renderTtsToAac(text: String): File? {
        val engine = tts ?: return null
        val wav = File(cacheDir, "tts_in_${System.currentTimeMillis()}.wav")
        val m4a = File(cacheDir, "tts_out_${System.currentTimeMillis()}.m4a")
        val latch = CountDownLatch(1)
        var ok = false

        engine.setPitch(selectedVoice.pitch)
        engine.setSpeechRate(selectedVoice.rate)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                ok = wav.exists() && wav.length() > 100L
                latch.countDown()
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                latch.countDown()
            }
        })

        val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ALL_IN_ONE_TTS") }
        if (engine.synthesizeToFile(text, params, wav, "ALL_IN_ONE_TTS") != TextToSpeech.SUCCESS) return null
        latch.await(15, TimeUnit.SECONDS)
        if (!ok) return null
        return if (SoftMusicGenerator.wavToAacM4a(wav, m4a)) m4a else null
    }

    private fun savePngSnapshotToGallery() {
        val w = stageView.width
        val h = stageView.height
        if (w <= 0 || h <= 0) return

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        stageView.draw(Canvas(bmp))
        val tmpPng = File(cacheDir, "snap_${System.currentTimeMillis()}.png")
        FileOutputStream(tmpPng).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        saveMediaToGallery(tmpPng, "image/png", Environment.DIRECTORY_PICTURES + "/AvatarStudio", MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        updateStatusBar("PNG গ্যালারিতে সেভ হয়েছে")
    }

    private fun saveMediaToGallery(file: File, mime: String, relPath: String, collectionUri: Uri) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(collectionUri, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out ->
            FileInputStream(file).use { ins -> ins.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        }
        Toast.makeText(this, "গ্যালারিতে সেভ হয়েছে: ${file.name}", Toast.LENGTH_LONG).show()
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_MUSIC && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val out = File(cacheDir, "bg_track_${System.currentTimeMillis()}.m4a")
            contentResolver.openInputStream(uri)?.use { ins ->
                out.outputStream().use { outs -> ins.copyTo(outs) }
            }
            bgMusicFile = out
            updateStatusBar("ব্যাকগ্রাউন্ড মিউজিক যুক্ত হয়েছে")
        }
    }
}

// ব্যাকগ্রাউন্ড মিউজিক ও অডিও মিক্সার/এনকোডার
object SoftMusicGenerator {
    fun createWav(outFile: File, durationSec: Int): File {
        val sampleRate = 44100
        val total = sampleRate * durationSec
        val pcm = ShortArray(total)
        val notes = floatArrayOf(261.63f, 392.00f, 440.00f, 349.23f)
        val step = sampleRate * 3
        for (i in 0 until total) {
            val freq = notes[(i / step) % notes.size]
            val t = i.toDouble() / sampleRate
            val env = (0.5 + 0.5 * sin(2.0 * PI * 0.5 * t)).toFloat()
            val v = (sin(2.0 * PI * freq * t) * 0.14 * env * Short.MAX_VALUE).toInt()
            pcm[i] = v.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        writeWav(outFile, pcm, sampleRate)
        return outFile
    }

    fun mixFilesToWav(voiceFile: File, bgFile: File?, outWav: File, voiceGain: Float, bgGain: Float): File {
        val rate = 44100
        val vPcm = decodeToMonoPcm16(voiceFile, rate)
        val bPcm = bgFile?.let { decodeToMonoPcm16(it, rate) }
        val len = vPcm.size.coerceAtLeast(1)
        val out = ShortArray(len)
        for (i in 0 until len) {
            val vv = if (i < vPcm.size) vPcm[i] * voiceGain else 0f
            val bb = if (bPcm != null && bPcm.isNotEmpty()) bPcm[i % bPcm.size] * bgGain else 0f
            out[i] = (vv + bb).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        writeWav(outWav, out, rate)
        return outWav
    }

    fun wavToAacM4a(wavFile: File, m4aFile: File): Boolean {
        return try {
            val bytes = wavFile.readBytes()
            if (bytes.size <= 44) return false
            val rate = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 48000)
            val ch = ByteBuffer.wrap(bytes, 22, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceIn(1, 2)
            val pcm = bytes.copyOfRange(44, bytes.size)

            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, ch).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            val muxer = MediaMuxer(m4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1
            var started = false
            val info = MediaCodec.BufferInfo()
            var offset = 0
            var ptsUs = 0L
            var inputDone = false

            while (true) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        buf.clear()
                        if (offset >= pcm.size) {
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val chunk = minOf(buf.capacity(), pcm.size - offset)
                            buf.put(pcm, offset, chunk)
                            codec.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                            offset += chunk
                            ptsUs += ((chunk / (2 * ch)) * 1_000_000L) / rate
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                } else if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    if (info.size > 0 && started) {
                        outBuf.position(info.offset); outBuf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, outBuf, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
            codec.stop(); codec.release()
            if (started) muxer.stop()
            muxer.release()
            m4aFile.exists() && m4aFile.length() > 100L
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeToMonoPcm16(file: File, targetRate: Int): ShortArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val out = ByteArrayOutputStream()
        var srcRate = targetRate
        var srcCh = 1
        try {
            extractor.setDataSource(file.absolutePath)
            var tIdx = -1
            var fmt: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    tIdx = i; fmt = f; break
                }
            }
            if (tIdx < 0 || fmt == null) return ShortArray(0)
            srcRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE, targetRate)
            srcCh = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT, 1)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0)
            extractor.selectTrack(tIdx)
            codec = MediaCodec.createDecoderByType(mime).apply { configure(fmt, null, null, 0); start() }
            val info = MediaCodec.BufferInfo()
            var inDone = false; var outDone = false
            while (!outDone) {
                if (!inDone) {
                    val iIdx = codec.dequeueInputBuffer(10_000)
                    if (iIdx >= 0) {
                        val b = codec.getInputBuffer(iIdx)!!
                        val sz = extractor.readSampleData(b, 0)
                        if (sz < 0) {
                            codec.queueInputBuffer(iIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            codec.queueInputBuffer(iIdx, 0, sz, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val oIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (oIdx >= 0) {
                    val ob = codec.getOutputBuffer(oIdx)!!
                    if (info.size > 0) {
                        val arr = ByteArray(info.size); ob.get(arr); ob.clear(); out.write(arr)
                    }
                    codec.releaseOutputBuffer(oIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
        } catch (_: Exception) {
            return ShortArray(0)
        } finally {
            try { codec?.stop(); codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
        val raw = out.toByteArray()
        if (raw.size < 2) return ShortArray(0)
        val sb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val shorts = ShortArray(sb.remaining()); sb.get(shorts)
        val monoLen = shorts.size / srcCh.coerceAtLeast(1)
        val mono = ShortArray(monoLen) { i ->
            var acc = 0
            for (c in 0 until srcCh) acc += shorts[i * srcCh + c].toInt()
            (acc / srcCh.coerceAtLeast(1)).toShort()
        }
        if (srcRate == targetRate || mono.isEmpty()) return mono
        val ratio = srcRate.toDouble() / targetRate.toDouble()
        val rLen = (mono.size / ratio).toInt().coerceAtLeast(1)
        return ShortArray(rLen) { idx -> mono[(idx * ratio).toInt().coerceIn(0, mono.lastIndex)] }
    }

    private fun writeWav(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataSize = pcm.size * 2
        val header = ByteArray(44)
        val byteRate = sampleRate * 2
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        writeLE32(header, 4, 36 + dataSize)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        writeLE32(header, 16, 16); writeLE16(header, 20, 1); writeLE16(header, 22, 1)
        writeLE32(header, 24, sampleRate); writeLE32(header, 28, byteRate)
        writeLE16(header, 32, 2); writeLE16(header, 34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        writeLE32(header, 40, dataSize)
        val buf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) buf.putShort(s)
        FileOutputStream(file).use { it.write(header); it.write(buf.array()) }
    }

    private fun writeLE32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte(); b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun writeLE16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }
}

// ভিডিও ও অডিও একসাথে MP4-এ এনকোড করার মিক্সার
object VideoAudioMuxer {
    fun encode(
        view: StudioStageView,
        audioFile: File?,
        outMp4: File,
        durationMs: Int,
        script: String,
        w: Int = 720,
        h: Int = 1280,
        fps: Int = 24
    ): Boolean {
        var codec: MediaCodec? = null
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
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(vFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = createInputSurface()
                start()
            }
            muxer = MediaMuxer(outMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var aFmt: MediaFormat? = null
            var extAudioTrack = -1
            if (audioFile != null && audioFile.exists()) {
                extractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                        extAudioTrack = i; aFmt = f; break
                    }
                }
            }

            var vTrack = -1; var aTrack = -1; var started = false
            val info = MediaCodec.BufferInfo()
            val totalFrames = ((durationMs / 1000f) * fps).toInt().coerceAtLeast(20)

            for (frame in 0 until totalFrames) {
                val prog = frame.toFloat() / totalFrames
                val idx = (prog * script.length).toInt().coerceIn(0, (script.length - 1).coerceAtLeast(0))
                val c = script.getOrElse(idx) { 'a' }
                val mouth = when (c.lowercaseChar()) {
                    ' ', '.', ',' -> MouthKind.SMILE
                    'o', 'u', 'ও', 'উ', 'ো', 'ু' -> MouthKind.ROUND_O
                    'm', 'b', 'p', 'ম', 'ব', 'প' -> MouthKind.CLOSED_M
                    'e', 'i', 'এ', 'ই', 'ে', 'ি' -> MouthKind.TEETH
                    else -> MouthKind.OPEN
                }

                val latch = CountDownLatch(1)
                val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(360), view.height.coerceAtLeast(640), Bitmap.Config.ARGB_8888)
                view.post {
                    view.setSpeechStep(abs(sin(frame * 0.45f)).coerceAtLeast(0.35f), mouth)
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
                    val st = codec.dequeueOutputBuffer(info, 5_000)
                    if (st == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !started) {
                        vTrack = muxer.addTrack(codec.outputFormat)
                        if (aFmt != null) aTrack = muxer.addTrack(aFmt)
                        muxer.start(); started = true
                    } else if (st >= 0) {
                        val b = codec.getOutputBuffer(st)!!
                        if (info.size > 0 && started) {
                            b.position(info.offset); b.limit(info.offset + info.size)
                            muxer.writeSampleData(vTrack, b, info)
                        }
                        codec.releaseOutputBuffer(st, false)
                    } else break
                }
                Thread.sleep((1000L / fps).coerceAtLeast(25L))
            }

            codec.signalEndOfInputStream()
            while (true) {
                val st = codec.dequeueOutputBuffer(info, 10_000)
                if (st >= 0) {
                    val b = codec.getOutputBuffer(st)!!
                    if (info.size > 0 && started) {
                        b.position(info.offset); b.limit(info.offset + info.size)
                        muxer.writeSampleData(vTrack, b, info)
                    }
                    codec.releaseOutputBuffer(st, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else break
            }

            if (started && extractor != null && extAudioTrack >= 0 && aTrack >= 0) {
                extractor.selectTrack(extAudioTrack)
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
            view.post { view.setSpeechStep(0f, MouthKind.SMILE) }
            true
        } catch (_: Exception) {
            false
        } finally {
            try { extractor?.release() } catch (_: Exception) {}
            try { codec?.stop(); codec?.release() } catch (_: Exception) {}
            try { surface?.release() } catch (_: Exception) {}
            try { muxer?.stop(); muxer?.release() } catch (_: Exception) {}
        }
    }
}

// এডিটিং বোর্ড ক্যানভাস (লিপ-সিং + হাত-পা + হাঁটা + ব্যাগ + ড্রেস)
class StudioStageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var currentProfile: StudioProfile? = null
        private set
    private var outfit = OutfitPreset("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)
    private var speechAmp = 0f
    private var mouthKind = MouthKind.SMILE
    private var gesture = BodyGesture.IDLE
    private var hasBag = false
    private var isWalking = false
    private var activeUntil = 0L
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
                if (System.currentTimeMillis() > activeUntil) {
                    isWalking = false
                    hasBag = false
                    gesture = BodyGesture.IDLE
                }
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setProfile(p: StudioProfile) { currentProfile = p; outfit = OutfitPreset("ডিফল্ট", p.shirt, p.pants, false); invalidate() }
    fun setOutfit(o: OutfitPreset) { outfit = o; invalidate() }
    fun setSpeechStep(amp: Float, m: MouthKind) { speechAmp = amp; mouthKind = m; invalidate() }

    fun triggerPromptAction(hasBag: Boolean, isWalking: Boolean, gesture: BodyGesture, durationMs: Long) {
        this.hasBag = hasBag
        this.isWalking = isWalking
        this.gesture = gesture
        this.activeUntil = System.currentTimeMillis() + durationMs
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = currentProfile ?: return
        canvas.drawColor(Color.parseColor("#F7F8FA"))

        val active = System.currentTimeMillis() < activeUntil || speechAmp > 0.08f
        val wave = if (active) (if (speechAmp > 0.08f) speechAmp else 0.7f) * abs(sin(tick * 2.2f)) else 0f
        val walkSwing = if (active && isWalking) sin(tick * 1.4f) * 24f else 0f
        val bounce = wave * 12f

        val cx = width / 2f
        val groundY = height * 0.88f
        val hipY = groundY - 145f - bounce
        val shY = hipY - 135f
        val headY = shY - 88f

        // পা ও জুতা
        stroke.color = outfit.bottom
        stroke.strokeWidth = 24f
        canvas.drawLine(cx - 32f, hipY, cx - 36f + walkSwing, groundY - 22f, stroke)
        canvas.drawLine(cx + 32f, hipY, cx + 36f - walkSwing, groundY - 22f, stroke)

        fill.color = Color.parseColor("#6D4C41")
        canvas.drawRoundRect(RectF(cx - 68f + walkSwing, groundY - 32f, cx - 10f + walkSwing, groundY), 14f, 14f, fill)
        canvas.drawRoundRect(RectF(cx + 10f - walkSwing, groundY - 32f, cx + 68f - walkSwing, groundY), 14f, 14f, fill)

        // বাম ও ডান হাত
        val rightHandX: Float
        val rightHandY: Float
        when (gesture) {
            BodyGesture.SHRUG -> {
                rightHandX = cx + 125f
                rightHandY = shY + 25f - wave * 25f
            }
            BodyGesture.HIPS -> {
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

        // প্যান্ট ও শার্ট
        fill.color = outfit.bottom
        canvas.drawRoundRect(RectF(cx - 54f, hipY - 24f, cx + 54f, hipY + 26f), 14f, 14f, fill)

        fill.color = outfit.top
        canvas.drawRoundRect(RectF(cx - 58f, shY, cx + 58f, hipY - 12f), 20f, 20f, fill)

        if (outfit.hasTieOrVest) {
            fill.color = Color.parseColor("#1A237E")
            canvas.drawRect(cx - 6f, shY + 12f, cx + 6f, hipY - 24f, fill)
        }

        // মাথা, চুল, দাড়ি, চোখ, চশমা ও লিপ-সিং মুখ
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
        when (mouthKind) {
            MouthKind.CLOSED_M -> {
                stroke.color = Color.BLACK; stroke.strokeWidth = 4f
                canvas.drawLine(cx - 18f, mY, cx + 18f, mY, stroke)
            }
            MouthKind.TEETH -> {
                fill.color = Color.WHITE
                val r = RectF(cx - 20f, mY - 8f, cx + 20f, mY + 8f)
                canvas.drawRoundRect(r, 8f, 8f, fill)
                stroke.color = Color.BLACK; stroke.strokeWidth = 3f
                canvas.drawRoundRect(r, 8f, 8f, stroke)
            }
            MouthKind.ROUND_O -> {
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
