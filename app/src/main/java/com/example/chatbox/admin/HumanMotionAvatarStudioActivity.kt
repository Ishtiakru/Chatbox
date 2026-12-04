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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object HumanStudioLauncher {
    fun launch(context: Context) {
        context.startActivity(Intent(context, HumanMotionAvatarStudioActivity::class.java))
    }
}

data class HumanCharData(
    val id: String,
    val name: String,
    val isFemale: Boolean,
    val hasGlasses: Boolean,
    val hasBeard: Boolean,
    val skinColor: Int,
    val hairColor: Int,
    val defaultTop: Int,
    val defaultBottom: Int
)

data class HumanClothData(
    val name: String,
    val topColor: Int,
    val bottomColor: Int,
    val hasTie: Boolean = false
)

data class HumanVoiceData(
    val name: String,
    val pitch: Float,
    val speed: Float
)

private enum class StudioMenuTab { CHARACTER, VOICE, CLOTHS }

class HumanMotionAvatarStudioActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var stageView: HumanRigCanvasView
    private lateinit var tvStatus: TextView
    private lateinit var drawerScroll: HorizontalScrollView
    private lateinit var drawerRow: LinearLayout
    private lateinit var etPrompt: EditText
    private lateinit var btnRecord: Button
    private lateinit var btnPreview: Button
    private lateinit var btnSaveMp4: Button
    private lateinit var btnSavePng: Button

    private var tts: TextToSpeech? = null
    private var activeTab: StudioMenuTab? = null
    private var currentVoice = HumanVoiceData("স্বাভাবিক কণ্ঠ", 1.00f, 0.98f)
    private var currentCloth = HumanClothData("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)

    private var isRecording = false
    private var mediaRecorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var recordedVoiceFile: File? = null

    private val characters = listOf(
        HumanCharData("1", "সজীব", false, true, false, Color.parseColor("#F5CBA7"), Color.parseColor("#4E342E"), Color.parseColor("#F5F5F5"), Color.parseColor("#37474F")),
        HumanCharData("2", "জহির", false, false, false, Color.parseColor("#E0AC69"), Color.parseColor("#212121"), Color.parseColor("#E53935"), Color.parseColor("#1E88E5")),
        HumanCharData("3", "সায়রা", true, true, false, Color.parseColor("#FAD7A0"), Color.parseColor("#212121"), Color.parseColor("#CFD8DC"), Color.parseColor("#263238")),
        HumanCharData("4", "রেড ভেস্ট", false, true, false, Color.parseColor("#F5CBA7"), Color.parseColor("#2C2C2C"), Color.parseColor("#C62828"), Color.parseColor("#1A237E")),
        HumanCharData("5", "হুডি গার্ল", true, false, false, Color.parseColor("#FAD7A0"), Color.parseColor("#4E342E"), Color.parseColor("#FAFAFA"), Color.parseColor("#455A64")),
        HumanCharData("6", "দাড়িওয়ালা ভাই", false, false, true, Color.parseColor("#F5CBA7"), Color.parseColor("#3E2723"), Color.parseColor("#D86A42"), Color.parseColor("#3E2723")),
        HumanCharData("7", "অফিস টাই", false, false, true, Color.parseColor("#E0AC69"), Color.parseColor("#212121"), Color.parseColor("#FBE9E7"), Color.parseColor("#37474F")),
        HumanCharData("8", "দাদুভাই", false, true, true, Color.parseColor("#EDBB99"), Color.LTGRAY, Color.parseColor("#ECEFF1"), Color.parseColor("#455A64"))
    )

    private val voices = listOf(
        HumanVoiceData("স্বাভাবিক কণ্ঠ", 1.00f, 0.98f),
        HumanVoiceData("ছেলে কণ্ঠ", 1.06f, 1.00f),
        HumanVoiceData("মেয়ে কণ্ঠ", 1.15f, 1.02f),
        HumanVoiceData("শিশু/কার্টুন", 1.24f, 1.05f),
        HumanVoiceData("দাদু কণ্ঠ", 0.88f, 0.92f)
    )

    private val cloths = listOf(
        HumanClothData("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false),
        HumanClothData("রেড সোয়েটার", Color.parseColor("#C62828"), Color.parseColor("#1A237E"), true),
        HumanClothData("অরেঞ্জ পোলো", Color.parseColor("#D86A42"), Color.parseColor("#3E2723"), false),
        HumanClothData("অফিস টাই", Color.parseColor("#ECEFF1"), Color.parseColor("#263238"), true),
        HumanClothData("হুডি স্টাইল", Color.parseColor("#FFFFFF"), Color.parseColor("#455A64"), false),
        HumanClothData("ব্লু ক্যাজুয়াল", Color.parseColor("#1E88E5"), Color.parseColor("#212121"), false)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111116"))
            setPadding(14, 72, 14, 14)
        }

        // টপ মেনু বার
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        topBar.addView(makeBarButton("Character Bar") { toggleTab(StudioMenuTab.CHARACTER) })
        topBar.addView(makeBarButton("Voice Bar") { toggleTab(StudioMenuTab.VOICE) })
        topBar.addView(makeBarButton("Cloths Bar") { toggleTab(StudioMenuTab.CLOTHS) })
        root.addView(topBar)

        drawerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, 6, 0, 4)
        }
        drawerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        drawerScroll.addView(drawerRow)
        root.addView(drawerScroll)

        tvStatus = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#80CBC4"))
            textSize = 11f
            setBackgroundColor(Color.parseColor("#1B1B24"))
            setPadding(12, 8, 12, 8)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 6, 0, 6) }
            layoutParams = lp
        }
        root.addView(tvStatus)

        stageView = HumanRigCanvasView(this).apply {
            setCharacter(characters[0])
            setCloth(currentCloth)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(stageView)
        refreshStatus("রেডি")

        val promptBar = LinearLayout(this).apply {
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
        val btnAction = Button(this).apply {
            text = "অ্যাকশন ও ভয়েস"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { runPromptAndVoice() }
        }
        promptBar.addView(etPrompt)
        promptBar.addView(btnAction)
        root.addView(promptBar)

        val voiceBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 6)
        }
        btnRecord = Button(this).apply {
            text = "🎙️ ভয়েস রেকর্ড"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!isRecording) startRecord() else stopRecord() }
        }
        btnPreview = Button(this).apply {
            text = "▶️ ভয়েস প্লে"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#00897B"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { playVoiceOnlyOrPrompt() }
        }
        voiceBar.addView(btnRecord)
        voiceBar.addView(btnPreview)
        root.addView(voiceBar)

        val saveBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        btnSaveMp4 = Button(this).apply {
            text = "⬇️ ডাউনলোড MP4"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f)
            setOnClickListener { exportMp4() }
        }
        btnSavePng = Button(this).apply {
            text = "🖼️ ডাউনলোড PNG"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#455A64"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f)
                .apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { exportPng() }
        }
        saveBar.addView(btnSaveMp4)
        saveBar.addView(btnSavePng)
        root.addView(saveBar)

        setContentView(root)
    }

    private fun makeBarButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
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

    private fun toggleTab(tab: StudioMenuTab) {
        if (activeTab == tab && drawerScroll.visibility == View.VISIBLE) {
            drawerScroll.visibility = View.GONE
            activeTab = null
            return
        }
        activeTab = tab
        drawerRow.removeAllViews()
        drawerScroll.visibility = View.VISIBLE

        when (tab) {
            StudioMenuTab.CHARACTER -> {
                characters.forEach { ch ->
                    drawerRow.addView(makeChip(ch.name) {
                        stageView.setCharacter(ch)
                        refreshStatus("Character: ${ch.name}")
                    })
                }
            }
            StudioMenuTab.VOICE -> {
                voices.forEach { v ->
                    drawerRow.addView(makeChip(v.name) {
                        currentVoice = v
                        tts?.setPitch(v.pitch)
                        tts?.setSpeechRate(v.speed)
                        refreshStatus("Voice: ${v.name}")
                    })
                }
            }
            StudioMenuTab.CLOTHS -> {
                cloths.forEach { c ->
                    drawerRow.addView(makeChip(c.name) {
                        currentCloth = c
                        stageView.setCloth(c)
                        refreshStatus("Cloth: ${c.name}")
                    })
                }
            }
        }
    }

    private fun makeChip(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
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

    private fun refreshStatus(note: String) {
        val cName = stageView.currentCharacter?.name ?: "None"
        val vState = if (recordedVoiceFile != null) "রেকর্ড ভয়েস রেডি" else "TTS ভয়েস রেডি"
        tvStatus.text = "$note | $cName | ${currentVoice.name} | ${currentCloth.name} | $vState"
    }

    private fun runPromptAndVoice() {
        val raw = etPrompt.text.toString().trim()
        val text = if (raw.isEmpty()) "সজীব ব্যাগ নিয়ে হাঁটছে" else raw

        characters.firstOrNull { text.contains(it.name) }?.let { matched ->
            stageView.setCharacter(matched)
        }

        val hasBag = text.contains("ব্যাগ") || text.contains("bag", ignoreCase = true)
        val isWalking = text.contains("হাঁট") || text.contains("চল") || text.contains("walk", ignoreCase = true) || hasBag
        val durationMs = (text.length * 105L / currentVoice.speed).toLong().coerceIn(2200L, 12000L)

        stageView.setAction(hasBag = hasBag, isWalking = isWalking, durationMs = durationMs)
        playVoiceOnlyOrPrompt(text, durationMs)
    }

    private fun playVoiceOnlyOrPrompt(fallbackText: String? = null, durationMs: Long = 3500L) {
        val rec = recordedVoiceFile
        if (rec != null && rec.exists() && rec.length() > 200L) {
            stopPlayer()
            player = MediaPlayer().apply {
                setDataSource(rec.absolutePath)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = PlaybackParams()
                        .setPitch(currentVoice.pitch)
                        .setSpeed(currentVoice.speed)
                }
                setOnCompletionListener {
                    stageView.setTalkAmp(0f)
                    refreshStatus("ভয়েস শেষ")
                }
                prepare()
                start()
            }
            stageView.setTalkAmp(0.8f)
            refreshStatus("রেকর্ড ভয়েস চলছে")
        } else {
            val say = fallbackText ?: etPrompt.text.toString().trim().ifEmpty { "সজীব ব্যাগ নিয়ে হাঁটছে" }
            tts?.setPitch(currentVoice.pitch)
            tts?.setSpeechRate(currentVoice.speed)
            tts?.speak(say, TextToSpeech.QUEUE_FLUSH, null, "HUMAN_RIG_TTS")
            stageView.setTalkAmp(0.75f)
            refreshStatus("ভয়েস চলছে: $say")
            stageView.postDelayed({ stageView.setTalkAmp(0f) }, durationMs)
        }
    }

    private fun startRecord() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 901)
            return
        }
        stopPlayer()
        isRecording = true
        btnRecord.text = "⏹️ থামুন"

        val outFile = File(cacheDir, "human_rec_${System.currentTimeMillis()}.m4a")
        recordedVoiceFile = outFile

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

        stageView.setTalkAmp(0.7f)
        refreshStatus("ভয়েস রেকর্ড হচ্ছে...")
    }

    private fun stopRecord() {
        isRecording = false
        btnRecord.text = "🎙️ ভয়েস রেকর্ড"
        stageView.setTalkAmp(0f)
        try { mediaRecorder?.stop(); mediaRecorder?.release() } catch (_: Exception) {}
        mediaRecorder = null
        refreshStatus("ভয়েস রেকর্ড সম্পন্ন")
    }

    private fun stopPlayer() {
        try { player?.stop(); player?.release() } catch (_: Exception) {}
        player = null
    }

    private fun exportMp4() {
        if (isRecording) stopRecord()
        stopPlayer()

        val prompt = etPrompt.text.toString().trim().ifEmpty { "সজীব ব্যাগ নিয়ে হাঁটছে" }
        val hasBag = prompt.contains("ব্যাগ") || prompt.contains("bag", ignoreCase = true)
        val isWalking = prompt.contains("হাঁট") || prompt.contains("চল") || prompt.contains("walk", ignoreCase = true) || hasBag
        stageView.setAction(hasBag = hasBag, isWalking = isWalking, durationMs = 5000L)

        btnSaveMp4.isEnabled = false
        refreshStatus("MP4 তৈরি হচ্ছে...")

        Thread {
            val audioFile: File? = if (recordedVoiceFile != null && recordedVoiceFile!!.exists() && recordedVoiceFile!!.length() > 200L) {
                val styledWav = File(cacheDir, "human_wav_${System.currentTimeMillis()}.wav")
                val styledM4a = File(cacheDir, "human_aac_${System.currentTimeMillis()}.m4a")
                HumanAudioUtil.styleVoice(recordedVoiceFile!!, styledWav, currentVoice.pitch, currentVoice.speed)
                if (HumanAudioUtil.wavToAac(styledWav, styledM4a)) styledM4a else recordedVoiceFile
            } else {
                null
            }

            val durationMs = if (audioFile != null && audioFile.exists()) {
                MediaPlayer().run {
                    try {
                        setDataSource(audioFile.absolutePath)
                        prepare()
                        duration.coerceAtLeast(2000)
                    } catch (_: Exception) {
                        3500
                    } finally {
                        release()
                    }
                }
            } else {
                (prompt.length * 105).coerceIn(2500, 12000)
            }

            val outMp4 = File(cacheDir, "human_avatar_${System.currentTimeMillis()}.mp4")
            val ok = HumanMp4Encoder.encode(stageView, audioFile, outMp4, durationMs)

            runOnUiThread {
                btnSaveMp4.isEnabled = true
                if (ok && outMp4.exists() && outMp4.length() > 1000L) {
                    saveMedia(outMp4, "video/mp4", Environment.DIRECTORY_MOVIES + "/AvatarStudio", MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                    refreshStatus("MP4 গ্যালারিতে সেভ হয়েছে")
                } else {
                    refreshStatus("MP4 সেভ করা যায়নি")
                }
            }
        }.start()
    }

    private fun exportPng() {
        val w = stageView.width
        val h = stageView.height
        if (w <= 0 || h <= 0) return
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        stageView.draw(Canvas(bmp))
        val tmp = File(cacheDir, "human_png_${System.currentTimeMillis()}.png")
        FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        saveMedia(tmp, "image/png", Environment.DIRECTORY_PICTURES + "/AvatarStudio", MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        refreshStatus("PNG গ্যালারিতে সেভ হয়েছে")
    }

    private fun saveMedia(file: File, mime: String, relPath: String, uriCol: Uri) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(uriCol, values) ?: return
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

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val lang = tts?.setLanguage(Locale("bn", "BD"))
            if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.US
            }
        }
    }

    override fun onDestroy() {
        if (isRecording) stopRecord()
        stopPlayer()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

private object HumanAudioUtil {
    fun styleVoice(srcFile: File, outWav: File, pitch: Float, speed: Float): File {
        val rate = 44100
        val pcm = decodeMono(srcFile, rate)
        val ratio = (pitch.coerceIn(0.85f, 1.25f) * speed.coerceIn(0.90f, 1.12f)).toDouble()
        val outLen = if (pcm.isEmpty()) rate * 2 else (pcm.size / ratio).toInt().coerceAtLeast(1)
        val out = ShortArray(outLen) { i ->
            if (pcm.isEmpty()) 0 else {
                val pos = i * ratio
                val i0 = pos.toInt().coerceIn(0, pcm.lastIndex)
                val i1 = (i0 + 1).coerceIn(0, pcm.lastIndex)
                val f = (pos - i0).toFloat()
                (pcm[i0] * (1f - f) + pcm[i1] * f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        writeWav(outWav, out, rate)
        return outWav
    }

    fun wavToAac(wavFile: File, m4aFile: File): Boolean {
        return try {
            val bytes = wavFile.readBytes()
            if (bytes.size <= 44) return false
            val rate = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 48000)
            val pcm = bytes.copyOfRange(44, bytes.size)
            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            val muxer = MediaMuxer(m4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1; var started = false
            val info = MediaCodec.BufferInfo()
            var off = 0; var pts = 0L; var done = false
            while (true) {
                if (!done) {
                    val idx = enc.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val b = enc.getInputBuffer(idx)!!
                        b.clear()
                        if (off >= pcm.size) {
                            enc.queueInputBuffer(idx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            done = true
                        } else {
                            val sz = minOf(b.capacity(), pcm.size - off)
                            b.put(pcm, off, sz)
                            enc.queueInputBuffer(idx, 0, sz, pts, 0)
                            off += sz
                            pts += ((sz / 2) * 1_000_000L) / rate
                        }
                    }
                }
                val oIdx = enc.dequeueOutputBuffer(info, 10_000)
                if (oIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(enc.outputFormat); muxer.start(); started = true
                } else if (oIdx >= 0) {
                    val ob = enc.getOutputBuffer(oIdx)!!
                    if (info.size > 0 && started) {
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        muxer.writeSampleData(track, ob, info)
                    }
                    enc.releaseOutputBuffer(oIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
            enc.stop(); enc.release()
            if (started) muxer.stop()
            muxer.release()
            m4aFile.exists() && m4aFile.length() > 100L
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeMono(file: File, targetRate: Int): ShortArray {
        val ext = MediaExtractor()
        var dec: MediaCodec? = null
        val out = ByteArrayOutputStream()
        var sRate = targetRate; var sCh = 1
        try {
            ext.setDataSource(file.absolutePath)
            var tIdx = -1; var fmt: MediaFormat? = null
            for (i in 0 until ext.trackCount) {
                val f = ext.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    tIdx = i; fmt = f; break
                }
            }
            if (tIdx < 0 || fmt == null) return ShortArray(0)
            sRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE, targetRate)
            sCh = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT, 1)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0)
            ext.selectTrack(tIdx)
            dec = MediaCodec.createDecoderByType(mime).apply { configure(fmt, null, null, 0); start() }
            val info = MediaCodec.BufferInfo()
            var inDone = false; var outDone = false
            while (!outDone) {
                if (!inDone) {
                    val iIdx = dec.dequeueInputBuffer(10_000)
                    if (iIdx >= 0) {
                        val b = dec.getInputBuffer(iIdx)!!
                        val sz = ext.readSampleData(b, 0)
                        if (sz < 0) {
                            dec.queueInputBuffer(iIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            dec.queueInputBuffer(iIdx, 0, sz, ext.sampleTime, 0); ext.advance()
                        }
                    }
                }
                val oIdx = dec.dequeueOutputBuffer(info, 10_000)
                if (oIdx >= 0) {
                    val ob = dec.getOutputBuffer(oIdx)!!
                    if (info.size > 0) {
                        val tmp = ByteArray(info.size); ob.get(tmp); ob.clear(); out.write(tmp)
                    }
                    dec.releaseOutputBuffer(oIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
        } catch (_: Exception) {
            return ShortArray(0)
        } finally {
            try { dec?.stop(); dec?.release() } catch (_: Exception) {}
            try { ext.release() } catch (_: Exception) {}
        }
        val raw = out.toByteArray()
        if (raw.size < 2) return ShortArray(0)
        val sb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val shorts = ShortArray(sb.remaining()); sb.get(shorts)
        val mLen = shorts.size / sCh.coerceAtLeast(1)
        val mono = ShortArray(mLen) { i ->
            var acc = 0
            for (c in 0 until sCh) acc += shorts[i * sCh + c].toInt()
            (acc / sCh.coerceAtLeast(1)).toShort()
        }
        if (sRate == targetRate || mono.isEmpty()) return mono
        val ratio = sRate.toDouble() / targetRate.toDouble()
        val rLen = (mono.size / ratio).toInt().coerceAtLeast(1)
        return ShortArray(rLen) { i -> mono[(i * ratio).toInt().coerceIn(0, mono.lastIndex)] }
    }

    private fun writeWav(file: File, pcm: ShortArray, rate: Int) {
        val dSz = pcm.size * 2
        val h = ByteArray(44)
        val bRate = rate * 2
        h[0] = 'R'.code.toByte(); h[1] = 'I'.code.toByte(); h[2] = 'F'.code.toByte(); h[3] = 'F'.code.toByte()
        le32(h, 4, 36 + dSz)
        h[8] = 'W'.code.toByte(); h[9] = 'A'.code.toByte(); h[10] = 'V'.code.toByte(); h[11] = 'E'.code.toByte()
        h[12] = 'f'.code.toByte(); h[13] = 'm'.code.toByte(); h[14] = 't'.code.toByte(); h[15] = ' '.code.toByte()
        le32(h, 16, 16); le16(h, 20, 1); le16(h, 22, 1)
        le32(h, 24, rate); le32(h, 28, bRate); le16(h, 32, 2); le16(h, 34, 16)
        h[36] = 'd'.code.toByte(); h[37] = 'a'.code.toByte(); h[38] = 't'.code.toByte(); h[39] = 'a'.code.toByte()
        le32(h, 40, dSz)
        val buf = ByteBuffer.allocate(dSz).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) buf.putShort(s)
        FileOutputStream(file).use { it.write(h); it.write(buf.array()) }
    }

    private fun le32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte(); b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun le16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte(); b[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }
}

private object HumanMp4Encoder {
    fun encode(view: HumanRigCanvasView, audioFile: File?, outMp4: File, durationMs: Int, w: Int = 720, h: Int = 1280, fps: Int = 24): Boolean {
        var enc: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var surf: Surface? = null
        var ext: MediaExtractor? = null
        return try {
            val vFmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(vFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surf = createInputSurface()
                start()
            }
            muxer = MediaMuxer(outMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var aTrackSrc = -1; var aFmt: MediaFormat? = null
            if (audioFile != null && audioFile.exists()) {
                ext = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
                for (i in 0 until ext.trackCount) {
                    val f = ext.getTrackFormat(i)
                    if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                        aTrackSrc = i; aFmt = f; break
                    }
                }
            }

            var vTrack = -1; var aTrack = -1; var started = false
            val info = MediaCodec.BufferInfo()
            val frames = ((durationMs / 1000f) * fps).toInt().coerceAtLeast(24)

            for (fIdx in 0 until frames) {
                val latch = CountDownLatch(1)
                val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(360), view.height.coerceAtLeast(640), Bitmap.Config.ARGB_8888)
                view.post {
                    view.setTalkAmp(abs(sin(fIdx * 0.35f)).coerceAtLeast(0.25f))
                    view.draw(Canvas(bmp))
                    latch.countDown()
                }
                latch.await(250, TimeUnit.MILLISECONDS)

                val s = surf ?: break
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
                    val st = enc.dequeueOutputBuffer(info, 5_000)
                    if (st == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !started) {
                        vTrack = muxer.addTrack(enc.outputFormat)
                        if (aFmt != null) aTrack = muxer.addTrack(aFmt)
                        muxer.start(); started = true
                    } else if (st >= 0) {
                        val b = enc.getOutputBuffer(st)!!
                        if (info.size > 0 && started) {
                            b.position(info.offset); b.limit(info.offset + info.size)
                            muxer.writeSampleData(vTrack, b, info)
                        }
                        enc.releaseOutputBuffer(st, false)
                    } else break
                }
                Thread.sleep((1000L / fps).coerceAtLeast(25L))
            }

            enc.signalEndOfInputStream()
            while (true) {
                val st = enc.dequeueOutputBuffer(info, 10_000)
                if (st >= 0) {
                    val b = enc.getOutputBuffer(st)!!
                    if (info.size > 0 && started) {
                        b.position(info.offset); b.limit(info.offset + info.size)
                        muxer.writeSampleData(vTrack, b, info)
                    }
                    enc.releaseOutputBuffer(st, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else break
            }

            if (started && ext != null && aTrackSrc >= 0 && aTrack >= 0) {
                ext.selectTrack(aTrackSrc)
                val ab = ByteBuffer.allocate(256 * 1024)
                val ai = MediaCodec.BufferInfo()
                while (true) {
                    val sz = ext.readSampleData(ab, 0)
                    if (sz < 0) break
                    ai.offset = 0; ai.size = sz
                    ai.presentationTimeUs = ext.sampleTime; ai.flags = ext.sampleFlags
                    muxer.writeSampleData(aTrack, ab, ai)
                    ext.advance()
                }
            }
            view.post { view.setTalkAmp(0f) }
            true
        } catch (_: Exception) {
            false
        } finally {
            try { ext?.release() } catch (_: Exception) {}
            try { enc?.stop(); enc?.release() } catch (_: Exception) {}
            try { surf?.release() } catch (_: Exception) {}
            try { muxer?.stop(); muxer?.release() } catch (_: Exception) {}
        }
    }
}

// জয়েন্ট ও আঙুলসহ স্বাভাবিক হাঁটার ক্যানভাস
class HumanRigCanvasView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var currentCharacter: HumanCharData? = null
        private set
    private var cloth = HumanClothData("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)
    private var talkAmp = 0f
    private var hasBag = false
    private var isWalking = false
    private var actionUntil = 0L
    private var phase = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    init {
        post(object : Runnable {
            override fun run() {
                phase += if (isWalking) 0.14f else 0.08f
                if (System.currentTimeMillis() > actionUntil) {
                    isWalking = false
                    hasBag = false
                }
                invalidate()
                postDelayed(this, 25)
            }
        })
    }

    fun setCharacter(c: HumanCharData) {
        currentCharacter = c
        cloth = HumanClothData("ডিফল্ট", c.defaultTop, c.defaultBottom, false)
        invalidate()
    }

    fun setCloth(c: HumanClothData) {
        cloth = c
        invalidate()
    }

    fun setTalkAmp(amp: Float) {
        talkAmp = amp
        invalidate()
    }

    fun setAction(hasBag: Boolean, isWalking: Boolean, durationMs: Long) {
        this.hasBag = hasBag
        this.isWalking = isWalking
        this.actionUntil = System.currentTimeMillis() + durationMs
    }

    private fun drawHandWithFingers(
        canvas: Canvas,
        wristX: Float,
        wristY: Float,
        angleRad: Float,
        skin: Int,
        gripBag: Boolean
    ) {
        fill.color = skin
        stroke.color = Color.BLACK
        stroke.strokeWidth = 3f

        // তালু
        canvas.drawCircle(wristX, wristY, 12f, fill)
        canvas.drawCircle(wristX, wristY, 12f, stroke)

        // ৪টি আঙুল ও ১টি বৃদ্ধাঙ্গুল
        val spread = if (gripBag) 0.14f else 0.24f
        for (i in -1..2) {
            val a = angleRad + i * spread
            val len = if (gripBag) 11f else 15f
            val fx = wristX + cos(a) * len
            val fy = wristY + sin(a) * len
            stroke.color = Color.BLACK
            stroke.strokeWidth = 6f
            canvas.drawLine(wristX, wristY, fx, fy, stroke)
            stroke.color = skin
            stroke.strokeWidth = 4f
            canvas.drawLine(wristX, wristY, fx, fy, stroke)
        }
    }

    private fun drawHumanLeg(
        canvas: Canvas,
        hipX: Float,
        hipY: Float,
        groundY: Float,
        stride: Float,
        lift: Float,
        pantsColor: Int
    ) {
        val footX = hipX + stride
        val footY = (groundY - 24f - lift).coerceAtMost(groundY - 24f)
        // হাঁটু সামনে ভাঁজ হবে
        val kneeX = (hipX + footX) * 0.5f + (if (stride > 0) 14f else 6f)
        val kneeY = (hipY + footY) * 0.5f

        stroke.color = Color.BLACK
        stroke.strokeWidth = 26f
        canvas.drawLine(hipX, hipY, kneeX, kneeY, stroke)
        canvas.drawLine(kneeX, kneeY, footX, footY, stroke)

        stroke.color = pantsColor
        stroke.strokeWidth = 20f
        canvas.drawLine(hipX, hipY, kneeX, kneeY, stroke)
        canvas.drawLine(kneeX, kneeY, footX, footY, stroke)

        // জুতা
        fill.color = Color.parseColor("#5D4037")
        stroke.color = Color.BLACK
        stroke.strokeWidth = 4f
        val shoeRect = RectF(footX - 24f, footY, footX + 34f, footY + 24f)
        canvas.drawRoundRect(shoeRect, 10f, 10f, fill)
        canvas.drawRoundRect(shoeRect, 10f, 10f, stroke)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = currentCharacter ?: return
        canvas.drawColor(Color.parseColor("#F7F8FA"))

        val active = System.currentTimeMillis() < actionUntil || talkAmp > 0.08f
        val walkCycle = if (active && isWalking) phase else 0f
        val talkWave = if (active) (if (talkAmp > 0.08f) talkAmp else 0.7f) * abs(sin(phase * 2.4f)) else 0f

        // স্বাভাবিক হাঁটার সময় প্রতিটি কদমে হালকা নিচে নামা (weight transfer)
        val stepDip = if (active && isWalking) abs(sin(walkCycle)) * 8f else 0f
        val cx = width / 2f
        val groundY = height * 0.88f
        val hipY = groundY - 145f + stepDip
        val shY = hipY - 135f + stepDip * 0.4f
        val headY = shY - 86f + sin(walkCycle * 2f) * 3f

        // বাম ও ডান পা (বিপরীত দশায় চলবে)
        val leftStride = sin(walkCycle) * 32f
        val rightStride = -sin(walkCycle) * 32f
        val leftLift = maxOf(0f, -cos(walkCycle) * 18f)
        val rightLift = maxOf(0f, cos(walkCycle) * 18f)

        drawHumanLeg(canvas, cx - 28f, hipY, groundY, leftStride, leftLift, cloth.bottomColor)
        drawHumanLeg(canvas, cx + 28f, hipY, groundY, rightStride, rightLift, cloth.bottomColor)

        // প্যান্ট ও শার্ট
        fill.color = cloth.bottomColor
        stroke.color = Color.BLACK
        stroke.strokeWidth = 4f
        val hipRect = RectF(cx - 52f, hipY - 22f, cx + 52f, hipY + 24f)
        canvas.drawRoundRect(hipRect, 14f, 14f, fill)
        canvas.drawRoundRect(hipRect, 14f, 14f, stroke)

        fill.color = cloth.topColor
        val torsoRect = RectF(cx - 56f, shY, cx + 56f, hipY - 12f)
        canvas.drawRoundRect(torsoRect, 20f, 20f, fill)
        canvas.drawRoundRect(torsoRect, 20f, 20f, stroke)

        if (cloth.hasTie) {
            fill.color = Color.parseColor("#1A237E")
            canvas.drawRect(cx - 6f, shY + 12f, cx + 6f, hipY - 22f, fill)
        }

        // বাম হাত (পা ডানে গেলে বাম হাত সামনে যাবে — আসল মানুষের মতো)
        val lShoulderX = cx - 54f
        val lShoulderY = shY + 14f
        val lSwing = if (active && isWalking) -sin(walkCycle) * 26f else sin(phase) * 4f
        val lElbowX = lShoulderX - 24f + lSwing * 0.5f
        val lElbowY = lShoulderY + 46f
        val lWristX = lElbowX - 10f + lSwing
        val lWristY = lElbowY + 42f

        stroke.color = Color.BLACK; stroke.strokeWidth = 18f
        canvas.drawLine(lShoulderX, lShoulderY, lElbowX, lElbowY, stroke)
        canvas.drawLine(lElbowX, lElbowY, lWristX, lWristY, stroke)
        stroke.color = c.skinColor; stroke.strokeWidth = 13f
        canvas.drawLine(lShoulderX, lShoulderY, lElbowX, lElbowY, stroke)
        canvas.drawLine(lElbowX, lElbowY, lWristX, lWristY, stroke)
        drawHandWithFingers(canvas, lWristX, lWristY, (Math.PI / 2.0).toFloat(), c.skinColor, false)

        // ডান হাত (ব্যাগ থাকলে ব্যাগ ধরবে)
        val rShoulderX = cx + 54f
        val rShoulderY = shY + 14f
        val rSwing = if (active && isWalking) sin(walkCycle) * (if (hasBag) 10f else 26f) else -sin(phase) * 4f
        val rElbowX = rShoulderX + 24f + rSwing * 0.5f
        val rElbowY = rShoulderY + 46f
        val rWristX = rElbowX + 10f + rSwing
        val rWristY = rElbowY + 42f

        stroke.color = Color.BLACK; stroke.strokeWidth = 18f
        canvas.drawLine(rShoulderX, rShoulderY, rElbowX, rElbowY, stroke)
        canvas.drawLine(rElbowX, rElbowY, rWristX, rWristY, stroke)
        stroke.color = c.skinColor; stroke.strokeWidth = 13f
        canvas.drawLine(rShoulderX, rShoulderY, rElbowX, rElbowY, stroke)
        canvas.drawLine(rElbowX, rElbowY, rWristX, rWristY, stroke)

        if (hasBag) {
            // ব্যাগের হাতল ও বডি (কব্জি ও আঙুল দিয়ে ধরা)
            stroke.color = Color.BLACK; stroke.strokeWidth = 5f
            canvas.drawArc(RectF(rWristX - 14f, rWristY - 4f, rWristX + 14f, rWristY + 20f), 180f, 180f, false, stroke)
            fill.color = Color.parseColor("#8D6E63")
            val bagRect = RectF(rWristX - 26f, rWristY + 14f, rWristX + 26f, rWristY + 68f)
            canvas.drawRoundRect(bagRect, 10f, 10f, fill)
            canvas.drawRoundRect(bagRect, 10f, 10f, stroke)
        }
        drawHandWithFingers(canvas, rWristX, rWristY, (Math.PI / 2.0).toFloat(), c.skinColor, hasBag)

        // মাথা, চুল, দাড়ি, চোখ, চশমা ও ঠোঁট
        fill.color = c.skinColor
        stroke.color = Color.BLACK; stroke.strokeWidth = 5f
        canvas.drawCircle(cx, headY, 56f, fill)
        canvas.drawCircle(cx, headY, 56f, stroke)

        fill.color = c.hairColor
        if (c.isFemale) {
            canvas.drawArc(RectF(cx - 62f, headY - 62f, cx + 62f, headY + 34f), 170f, 200f, true, fill)
        } else {
            canvas.drawArc(RectF(cx - 58f, headY - 60f, cx + 58f, headY - 6f), 180f, 180f, true, fill)
        }

        if (c.hasBeard) {
            fill.color = c.hairColor
            canvas.drawArc(RectF(cx - 46f, headY + 4f, cx + 46f, headY + 56f), 0f, 180f, true, fill)
        }

        val lookX = if (active) cos(phase) * 3f else 1.5f
        fill.color = Color.WHITE
        canvas.drawCircle(cx - 19f, headY - 8f, 11f, fill)
        canvas.drawCircle(cx + 19f, headY - 8f, 11f, fill)
        fill.color = Color.BLACK
        canvas.drawCircle(cx - 19f + lookX, headY - 8f, 4.5f, fill)
        canvas.drawCircle(cx + 19f + lookX, headY - 8f, 4.5f, fill)

        if (c.hasGlasses) {
            stroke.color = Color.BLACK; stroke.strokeWidth = 4f
            canvas.drawRect(RectF(cx - 32f, headY - 19f, cx - 6f, headY + 3f), stroke)
            canvas.drawRect(RectF(cx + 6f, headY - 19f, cx + 32f, headY + 3f), stroke)
            canvas.drawLine(cx - 6f, headY - 8f, cx + 6f, headY - 8f, stroke)
        }

        val mouthY = headY + 24f
        val mouthH = (5f + talkWave * 20f).coerceAtLeast(5f)
        fill.color = Color.parseColor("#880E4F")
        canvas.drawOval(RectF(cx - 16f, mouthY - mouthH / 2f, cx + 16f, mouthY + mouthH / 2f), fill)
    }
}
