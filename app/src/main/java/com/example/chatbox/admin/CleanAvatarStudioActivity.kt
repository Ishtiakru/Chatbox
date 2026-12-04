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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object CleanStudioLauncher {
    fun launch(context: Context) {
        context.startActivity(Intent(context, CleanAvatarStudioActivity::class.java))
    }
}

data class CleanCharacter(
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

data class CleanCloth(
    val name: String,
    val topColor: Int,
    val bottomColor: Int,
    val hasTie: Boolean = false
)

data class CleanVoice(
    val name: String,
    val pitch: Float,
    val speed: Float
)

private enum class CleanMenuType { CHARACTER, VOICE, CLOTHS }

class CleanAvatarStudioActivity : ComponentActivity() {

    private lateinit var board: CleanBoardView
    private lateinit var tvStatus: TextView
    private lateinit var drawerScroll: HorizontalScrollView
    private lateinit var drawerList: LinearLayout
    private lateinit var etPrompt: EditText
    private lateinit var btnRecord: Button
    private lateinit var btnPreview: Button
    private lateinit var btnSaveMp4: Button
    private lateinit var btnSavePng: Button

    private var openMenu: CleanMenuType? = null
    private var currentVoice = CleanVoice("নিজের কণ্ঠ", 1.00f, 1.00f)
    private var currentCloth = CleanCloth("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)

    private var isRecording = false
    private var recorder: MediaRecorder? = null
    private var levelMeter: AudioRecord? = null
    private var player: MediaPlayer? = null
    private var voiceFile: File? = null

    private val characterList = listOf(
        CleanCharacter("1", "সজীব", false, true, false, Color.parseColor("#F5CBA7"), Color.parseColor("#4E342E"), Color.parseColor("#F5F5F5"), Color.parseColor("#37474F")),
        CleanCharacter("2", "জহির", false, false, false, Color.parseColor("#E0AC69"), Color.parseColor("#212121"), Color.parseColor("#E53935"), Color.parseColor("#1E88E5")),
        CleanCharacter("3", "সায়রা", true, true, false, Color.parseColor("#FAD7A0"), Color.parseColor("#212121"), Color.parseColor("#CFD8DC"), Color.parseColor("#263238")),
        CleanCharacter("4", "রেড ভেস্ট", false, true, false, Color.parseColor("#F5CBA7"), Color.parseColor("#2C2C2C"), Color.parseColor("#C62828"), Color.parseColor("#1A237E")),
        CleanCharacter("5", "হুডি গার্ল", true, false, false, Color.parseColor("#FAD7A0"), Color.parseColor("#4E342E"), Color.parseColor("#FAFAFA"), Color.parseColor("#455A64")),
        CleanCharacter("6", "দাড়িওয়ালা ভাই", false, false, true, Color.parseColor("#F5CBA7"), Color.parseColor("#3E2723"), Color.parseColor("#D86A42"), Color.parseColor("#3E2723")),
        CleanCharacter("7", "অফিস টাই", false, false, true, Color.parseColor("#E0AC69"), Color.parseColor("#212121"), Color.parseColor("#FBE9E7"), Color.parseColor("#37474F")),
        CleanCharacter("8", "দাদুভাই", false, true, true, Color.parseColor("#EDBB99"), Color.LTGRAY, Color.parseColor("#ECEFF1"), Color.parseColor("#455A64"))
    )

    private val voiceList = listOf(
        CleanVoice("নিজের কণ্ঠ", 1.00f, 1.00f),
        CleanVoice("ছেলে কণ্ঠ", 1.08f, 1.02f),
        CleanVoice("মেয়ে কণ্ঠ", 1.18f, 1.02f),
        CleanVoice("শিশু/কার্টুন", 1.28f, 1.06f),
        CleanVoice("দাদু কণ্ঠ", 0.86f, 0.92f)
    )

    private val clothList = listOf(
        CleanCloth("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false),
        CleanCloth("রেড সোয়েটার", Color.parseColor("#C62828"), Color.parseColor("#1A237E"), true),
        CleanCloth("অরেঞ্জ পোলো", Color.parseColor("#D86A42"), Color.parseColor("#3E2723"), false),
        CleanCloth("অফিস টাই", Color.parseColor("#ECEFF1"), Color.parseColor("#263238"), true),
        CleanCloth("হুডি স্টাইল", Color.parseColor("#FFFFFF"), Color.parseColor("#455A64"), false),
        CleanCloth("ব্লু ক্যাজুয়াল", Color.parseColor("#1E88E5"), Color.parseColor("#212121"), false)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111116"))
            setPadding(14, 72, 14, 14)
        }

        // ১. টপ মেনু বার: Character Bar | Voice Bar | Cloths Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        topBar.addView(makeBarButton("Character Bar") { toggleMenu(CleanMenuType.CHARACTER) })
        topBar.addView(makeBarButton("Voice Bar") { toggleMenu(CleanMenuType.VOICE) })
        topBar.addView(makeBarButton("Cloths Bar") { toggleMenu(CleanMenuType.CLOTHS) })
        root.addView(topBar)

        // ২. মেনু অপশন ড্রয়ার
        drawerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, 6, 0, 4)
        }
        drawerList = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        drawerScroll.addView(drawerList)
        root.addView(drawerScroll)

        // ৩. স্ট্যাটাস বার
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

        // ৪. Main Editing Board
        board = CleanBoardView(this).apply {
            setCharacter(characterList[0])
            setCloth(currentCloth)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(board)
        refreshStatus("রেডি")

        // ৫. প্রম্পট ইনপুট + অ্যাকশন বাটন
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
            text = "অ্যাকশন"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { runPromptAction() }
        }
        promptBar.addView(etPrompt)
        promptBar.addView(btnAction)
        root.addView(promptBar)

        // ৬. ভয়েস রেকর্ড ও প্রিভিউ বার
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
            text = "▶️ প্রিভিউ"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#00897B"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { playPreview() }
        }
        voiceBar.addView(btnRecord)
        voiceBar.addView(btnPreview)
        root.addView(voiceBar)

        // ৭. ডাউনলোড বার (MP4 ও PNG)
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

    private fun toggleMenu(type: CleanMenuType) {
        if (openMenu == type && drawerScroll.visibility == View.VISIBLE) {
            drawerScroll.visibility = View.GONE
            openMenu = null
            return
        }
        openMenu = type
        drawerList.removeAllViews()
        drawerScroll.visibility = View.VISIBLE

        when (type) {
            CleanMenuType.CHARACTER -> {
                characterList.forEach { ch ->
                    drawerList.addView(makeChip(ch.name) {
                        board.setCharacter(ch)
                        refreshStatus("Character: ${ch.name}")
                    })
                }
            }
            CleanMenuType.VOICE -> {
                voiceList.forEach { v ->
                    drawerList.addView(makeChip(v.name) {
                        currentVoice = v
                        refreshStatus("Voice: ${v.name}")
                    })
                }
            }
            CleanMenuType.CLOTHS -> {
                clothList.forEach { c ->
                    drawerList.addView(makeChip(c.name) {
                        currentCloth = c
                        board.setCloth(c)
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
        val cName = board.currentCharacter?.name ?: "None"
        val vState = if (voiceFile != null) "ভয়েস যুক্ত" else "ভয়েস নেই"
        tvStatus.text = "$note | $cName | ${currentVoice.name} | ${currentCloth.name} | $vState"
    }

    private fun runPromptAction() {
        val raw = etPrompt.text.toString().trim()
        val text = if (raw.isEmpty()) "সজীব ব্যাগ নিয়ে হাঁটছে" else raw

        characterList.firstOrNull { text.contains(it.name) }?.let { matched ->
            board.setCharacter(matched)
        }

        val hasBag = text.contains("ব্যাগ") || text.contains("bag", ignoreCase = true)
        val isWalking = text.contains("হাঁট") || text.contains("চল") || text.contains("walk", ignoreCase = true) || hasBag

        board.setAction(hasBag = hasBag, isWalking = isWalking, durationMs = 4500L)
        refreshStatus("অ্যাকশন: ${if (hasBag) "ব্যাগ " else ""}${if (isWalking) "হাঁটছে" else "রেডি"}")
    }

    private fun startRecord() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 801)
            return
        }
        stopPreview()
        isRecording = true
        btnRecord.text = "⏹️ থামুন"

        val outFile = File(cacheDir, "clean_rec_${System.currentTimeMillis()}.m4a")
        voiceFile = outFile

        recorder = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
        levelMeter = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf).apply {
            startRecording()
        }

        refreshStatus("রেকর্ডিং চলছে...")
        Thread {
            val buf = ShortArray(minBuf)
            while (isRecording) {
                val n = levelMeter?.read(buf, 0, minBuf) ?: 0
                if (n > 0) {
                    var sum = 0L
                    for (i in 0 until n) sum += abs(buf[i].toInt())
                    val amp = ((sum / n) / 2400f).coerceIn(0f, 1.2f)
                    runOnUiThread { board.setTalkAmp(amp) }
                }
                Thread.sleep(30)
            }
        }.start()
    }

    private fun stopRecord() {
        isRecording = false
        btnRecord.text = "🎙️ ভয়েস রেকর্ড"
        board.setTalkAmp(0f)
        try { recorder?.stop(); recorder?.release() } catch (_: Exception) {}
        recorder = null
        try { levelMeter?.stop(); levelMeter?.release() } catch (_: Exception) {}
        levelMeter = null
        refreshStatus("রেকর্ডিং সম্পন্ন")
    }

    private fun playPreview() {
        val f = voiceFile
        if (f == null || !f.exists()) {
            Toast.makeText(this, "আগে ভয়েস রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
            return
        }
        stopPreview()
        runPromptAction()
        player = MediaPlayer().apply {
            setDataSource(f.absolutePath)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                playbackParams = PlaybackParams()
                    .setPitch(currentVoice.pitch)
                    .setSpeed(currentVoice.speed)
            }
            setOnCompletionListener {
                board.setTalkAmp(0f)
                refreshStatus("প্রিভিউ শেষ")
            }
            prepare()
            start()
        }
        refreshStatus("প্রিভিউ চলছে")
    }

    private fun stopPreview() {
        try { player?.stop(); player?.release() } catch (_: Exception) {}
        player = null
    }

    private fun exportMp4() {
        if (isRecording) stopRecord()
        stopPreview()
        val f = voiceFile
        if (f == null || !f.exists() || f.length() < 200L) {
            Toast.makeText(this, "আগে ভয়েস রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
            return
        }
        runPromptAction()
        btnSaveMp4.isEnabled = false
        refreshStatus("MP4 তৈরি হচ্ছে...")

        Thread {
            val styledWav = File(cacheDir, "clean_wav_${System.currentTimeMillis()}.wav")
            val styledM4a = File(cacheDir, "clean_aac_${System.currentTimeMillis()}.m4a")
            CleanAudioHelper.styleVoice(f, styledWav, currentVoice.pitch, currentVoice.speed)
            val audioToUse = if (CleanAudioHelper.wavToAac(styledWav, styledM4a)) styledM4a else f

            val durationMs = MediaPlayer().run {
                try {
                    setDataSource(audioToUse.absolutePath)
                    prepare()
                    duration.coerceAtLeast(1500)
                } catch (_: Exception) {
                    3000
                } finally {
                    release()
                }
            }

            val outMp4 = File(cacheDir, "clean_avatar_${System.currentTimeMillis()}.mp4")
            val ok = CleanMp4Encoder.encode(board, audioToUse, outMp4, durationMs)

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
        val w = board.width
        val h = board.height
        if (w <= 0 || h <= 0) return
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        board.draw(Canvas(bmp))
        val tmp = File(cacheDir, "clean_png_${System.currentTimeMillis()}.png")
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

    override fun onDestroy() {
        if (isRecording) stopRecord()
        stopPreview()
        super.onDestroy()
    }
}

private object CleanAudioHelper {
    fun styleVoice(srcFile: File, outWav: File, pitch: Float, speed: Float): File {
        val rate = 44100
        val pcm = decodeMono(srcFile, rate)
        val ratio = (pitch.coerceIn(0.82f, 1.32f) * speed.coerceIn(0.88f, 1.15f)).toDouble()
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

private object CleanMp4Encoder {
    fun encode(view: CleanBoardView, audioFile: File, outMp4: File, durationMs: Int, w: Int = 720, h: Int = 1280, fps: Int = 24): Boolean {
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

            ext = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
            var aTrackSrc = -1; var aFmt: MediaFormat? = null
            for (i in 0 until ext.trackCount) {
                val f = ext.getTrackFormat(i)
                if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    aTrackSrc = i; aFmt = f; break
                }
            }

            var vTrack = -1; var aTrack = -1; var started = false
            val info = MediaCodec.BufferInfo()
            val frames = ((durationMs / 1000f) * fps).toInt().coerceAtLeast(24)

            for (fIdx in 0 until frames) {
                val latch = CountDownLatch(1)
                val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(360), view.height.coerceAtLeast(640), Bitmap.Config.ARGB_8888)
                view.post {
                    view.setTalkAmp(abs(sin(fIdx * 0.4f)).coerceAtLeast(0.3f))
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

            if (started && aTrackSrc >= 0 && aTrack >= 0) {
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

class CleanBoardView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var currentCharacter: CleanCharacter? = null
        private set
    private var cloth = CleanCloth("হোয়াইট শার্ট", Color.parseColor("#F5F5F5"), Color.parseColor("#263238"), false)
    private var talkAmp = 0f
    private var hasBag = false
    private var isWalking = false
    private var actionUntil = 0L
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
                if (System.currentTimeMillis() > actionUntil) {
                    isWalking = false
                    hasBag = false
                }
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setCharacter(c: CleanCharacter) {
        currentCharacter = c
        cloth = CleanCloth("ডিফল্ট", c.defaultTop, c.defaultBottom, false)
        invalidate()
    }

    fun setCloth(c: CleanCloth) {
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = currentCharacter ?: return
        canvas.drawColor(Color.parseColor("#F7F8FA"))

        val active = System.currentTimeMillis() < actionUntil || talkAmp > 0.08f
        val wave = if (active) (if (talkAmp > 0.08f) talkAmp else 0.75f) * abs(sin(tick * 2.2f)) else 0f
        val walkSwing = if (active && isWalking) sin(tick * 1.4f) * 24f else 0f
        val bounce = wave * 12f

        val cx = width / 2f
        val groundY = height * 0.88f
        val hipY = groundY - 145f - bounce
        val shY = hipY - 135f
        val headY = shY - 88f

        // পা ও জুতা
        stroke.color = cloth.bottomColor
        stroke.strokeWidth = 24f
        canvas.drawLine(cx - 32f, hipY, cx - 36f + walkSwing, groundY - 22f, stroke)
        canvas.drawLine(cx + 32f, hipY, cx + 36f - walkSwing, groundY - 22f, stroke)

        fill.color = Color.parseColor("#6D4C41")
        canvas.drawRoundRect(RectF(cx - 68f + walkSwing, groundY - 32f, cx - 10f + walkSwing, groundY), 14f, 14f, fill)
        canvas.drawRoundRect(RectF(cx + 10f - walkSwing, groundY - 32f, cx + 68f - walkSwing, groundY), 14f, 14f, fill)

        // হাত
        val rightHandX = cx + 92f
        val rightHandY = shY + 72f - wave * 35f
        stroke.color = c.skinColor
        stroke.strokeWidth = 18f
        canvas.drawLine(cx - 56f, shY + 12f, cx - 94f, shY + 72f - wave * 35f, stroke)
        canvas.drawLine(cx + 56f, shY + 12f, rightHandX, rightHandY, stroke)

        fill.color = c.skinColor
        canvas.drawCircle(cx - 94f, shY + 72f - wave * 35f, 14f, fill)
        canvas.drawCircle(rightHandX, rightHandY, 14f, fill)

        // ব্যাগ (প্রম্পটে "ব্যাগ" থাকলে)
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
        fill.color = cloth.bottomColor
        canvas.drawRoundRect(RectF(cx - 54f, hipY - 24f, cx + 54f, hipY + 26f), 14f, 14f, fill)

        fill.color = cloth.topColor
        canvas.drawRoundRect(RectF(cx - 58f, shY, cx + 58f, hipY - 12f), 20f, 20f, fill)

        if (cloth.hasTie) {
            fill.color = Color.parseColor("#1A237E")
            canvas.drawRect(cx - 6f, shY + 12f, cx + 6f, hipY - 24f, fill)
        }

        // মাথা, চুল, দাড়ি, চোখ, চশমা ও মুখ
        fill.color = c.skinColor
        canvas.drawCircle(cx, headY, 58f, fill)

        fill.color = c.hairColor
        if (c.isFemale) {
            canvas.drawArc(RectF(cx - 64f, headY - 64f, cx + 64f, headY + 35f), 170f, 200f, true, fill)
        } else {
            canvas.drawArc(RectF(cx - 60f, headY - 62f, cx + 60f, headY - 6f), 180f, 180f, true, fill)
        }

        if (c.hasBeard) {
            fill.color = c.hairColor
            canvas.drawArc(RectF(cx - 48f, headY + 4f, cx + 48f, headY + 58f), 0f, 180f, true, fill)
        }

        val lx = if (active) cos(tick) * 4f else 2f
        fill.color = Color.WHITE
        canvas.drawCircle(cx - 20f, headY - 8f, 12f, fill)
        canvas.drawCircle(cx + 20f, headY - 8f, 12f, fill)
        fill.color = Color.BLACK
        canvas.drawCircle(cx - 20f + lx, headY - 8f, 5f, fill)
        canvas.drawCircle(cx + 20f + lx, headY - 8f, 5f, fill)

        if (c.hasGlasses) {
            stroke.color = Color.BLACK
            stroke.strokeWidth = 4f
            canvas.drawRect(RectF(cx - 34f, headY - 20f, cx - 6f, headY + 4f), stroke)
            canvas.drawRect(RectF(cx + 6f, headY - 20f, cx + 34f, headY + 4f), stroke)
            canvas.drawLine(cx - 6f, headY - 8f, cx + 6f, headY - 8f, stroke)
        }

        val mY = headY + 24f
        val mH = (6f + wave * 24f).coerceAtLeast(6f)
        fill.color = Color.parseColor("#880E4F")
        canvas.drawOval(RectF(cx - 18f, mY - mH / 2f, cx + 18f, mY + mH / 2f), fill)
    }
}
