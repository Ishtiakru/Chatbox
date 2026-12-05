package com.example.chatbox.admin

import android.Manifest
import android.graphics.TileMode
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
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

object CartoonStudioLauncher {
    fun launch(context: Context) {
        context.startActivity(Intent(context, CartoonComedyStudioActivity::class.java))
    }
}

data class CartoonChar(
    val name: String,
    val skinColor: Int,
    val hairColor: Int,
    val shirtColor: Int,
    val pantsColor: Int
)

enum class ComedyAction { SLAP, CAP_FLY, ARM_SPIN, WIGGLE, SKY }

private val CHAR_PRESETS = listOf(
    CartoonChar("সজীব", Color.parseColor("#F5CBA7"), Color.parseColor("#4E342E"), Color.parseColor("#E53935"), Color.parseColor("#37474F")),
    CartoonChar("জহির", Color.parseColor("#E0AC69"), Color.parseColor("#212121"), Color.parseColor("#1E88E5"), Color.parseColor("#263238")),
    CartoonChar("সায়রা", Color.parseColor("#FAD7A0"), Color.parseColor("#6D4C41"), Color.parseColor("#2E7D32"), Color.parseColor("#455A64"))
)

// ===== প্রসিদুরাল কার্টুন সাউন্ড ইফেক্ট (কোনো অডিও ফাইল লাগবে না) =====
object CartoonSfx {
    private const val RATE = 44100

    private fun play(pcm: ShortArray) {
        if (pcm.isEmpty()) return
        try {
            @Suppress("DEPRECATION")
            val track = AudioTrack(
                AudioManager.STREAM_MUSIC, RATE,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                pcm.size * 2, AudioTrack.MODE_STATIC
            )
            track.write(pcm, 0, pcm.size)
            track.play()
            val durMs = (pcm.size.toDouble() / RATE * 1000).toLong() + 60
            Thread {
                Thread.sleep(durMs)
                try { if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop() } catch (_: Exception) {}
                try { track.release() } catch (_: Exception) {}
            }.start()
        } catch (_: Exception) {}
    }

    private fun tone(f0: Float, f1: Float, durMs: Int, amp: Float): ShortArray {
        val n = RATE * durMs / 1000
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val f = f0 + (f1 - f0) * t
            val env = (1f - t).coerceIn(0f, 1f)
            out[i] = (sin(2.0 * PI * f * i / RATE) * amp * env).toInt().toShort()
        }
        return out
    }

    private fun noise(durMs: Int, amp: Float, attack: Float = 0.1f): ShortArray {
        val n = RATE * durMs / 1000
        val out = ShortArray(n)
        val rnd = Random
        for (i in 0 until n) {
            val t = i.toFloat() / n
            val env = if (t < attack) t / attack else (1f - (t - attack) / (1f - attack)).coerceIn(0f, 1f)
            out[i] = ((rnd.nextInt(20000) - 10000) * amp * env).toInt().toShort()
        }
        return out
    }

    private fun mix(a: ShortArray, b: ShortArray): ShortArray {
        val n = maxOf(a.size, b.size)
        val out = ShortArray(n)
        for (i in 0 until n) {
            var v = 0
            if (i < a.size) v += a[i].toInt()
            if (i < b.size) v += b[i].toInt()
            out[i] = v.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun slap() {
        play(mix(noise(70, 7000f), tone(110f, 70f, 90, 9000f)))
    }
    fun whoosh() {
        play(noise(240, 6000f, 0.2f))
    }
    fun spin() {
        play(mix(tone(220f, 620f, 260, 8000f), noise(220, 3000f)))
    }
    fun boing() {
        play(tone(180f, 520f, 280, 9000f))
    }
    fun pop() {
        play(tone(420f, 720f, 120, 8000f))
    }
    fun cloud() {
        play(tone(520f, 380f, 360, 5000f))
    }
}

class CartoonComedyStudioActivity : ComponentActivity() {

    private lateinit var stage: CartoonStageView
    private lateinit var tvStatus: TextView

    private var charCount = 3
    private var isRecording = false
    private var mediaRecorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var voiceFile: File? = null
    private var actionTarget = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111116"))
            setPadding(14, 76, 14, 14)
        }

        // অ্যাকশন বাটন বার
        val actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        actionBar.addView(makeActionButton("👋 চড় মারা") { trigger(ComedyAction.SLAP) })
        actionBar.addView(makeActionButton("🚁 ক্যাপ ওড়া") { trigger(ComedyAction.CAP_FLY) })
        actionBar.addView(makeActionButton("🌀 হাত ঘুরা") { trigger(ComedyAction.ARM_SPIN) })
        actionBar.addView(makeActionButton("💃 ডান্স") { trigger(ComedyAction.WIGGLE) })
        actionBar.addView(makeActionButton("☁️ আকাশ") { trigger(ComedyAction.SKY) })
        root.addView(actionBar)

        // ক্যারেক্টার সংখ্যা চিপ
        val countBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 4)
        }
        countBar.addView(makeChip("1 জন") { setCharCount(1) })
        countBar.addView(makeChip("2 জন") { setCharCount(2) })
        countBar.addView(makeChip("3 জন") { setCharCount(3) })
        root.addView(countBar)

        tvStatus = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#80CBC4"))
            textSize = 11f
            setBackgroundColor(Color.parseColor("#1B1B24"))
            setPadding(12, 8, 12, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 6, 0, 6) }
        }
        root.addView(tvStatus)

        stage = CartoonStageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(stage)
        refreshStatus("রেডি")

        // ভয়েস বার
        val voiceBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 6)
        }
        val btnRecord = Button(this).apply {
            text = "🎙️ ভয়েস রেকর্ড"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!isRecording) startRecord() else stopRecord() }
        }
        val btnPlay = Button(this).apply {
            text = "▶️ প্লে"
            textSize = 11f
            setBackgroundColor(Color.parseColor("#00897B"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { playVoiceSafe() }
        }
        voiceBar.addView(btnRecord)
        voiceBar.addView(btnPlay)
        root.addView(voiceBar)

        // সেভ বার
        val saveBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val btnMp4 = Button(this).apply {
            text = "⬇️ সেভ ভিডিও (MP4)"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f)
            setOnClickListener { exportMp4() }
        }
        val btnPng = Button(this).apply {
            text = "🖼️ PNG"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#455A64"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.6f)
                .apply { setMargins(8, 0, 0, 0) }
            setOnClickListener { exportPng() }
        }
        saveBar.addView(btnMp4)
        saveBar.addView(btnPng)
        root.addView(saveBar)

        setContentView(root)
    }

    private fun makeActionButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 10f
        minHeight = 0
        minimumHeight = 0
        setPadding(6, 8, 6, 8)
        setBackgroundColor(Color.parseColor("#262634"))
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { setMargins(3, 0, 3, 0) }
        setOnClickListener { onClick() }
    }

    private fun makeChip(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 11f
        minHeight = 0
        minimumHeight = 0
        setPadding(14, 6, 14, 6)
        setBackgroundColor(Color.parseColor("#323246"))
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 8, 0) }
        setOnClickListener { onClick() }
    }

    private fun setCharCount(n: Int) {
        charCount = n
        stage.setCharCount(n)
        refreshStatus("ক্যারেক্টার: $n জন")
    }

    private fun trigger(action: ComedyAction) {
        val target = actionTarget % charCount
        actionTarget++
        stage.triggerAction(action, target, playSfx = true)
        refreshStatus("অ্যাকশন: ${actionLabel(action)}")
    }

    private fun actionLabel(a: ComedyAction): String = when (a) {
        ComedyAction.SLAP -> "চড় মারা"
        ComedyAction.CAP_FLY -> "ক্যাপ ওড়া"
        ComedyAction.ARM_SPIN -> "হাত ঘুরা"
        ComedyAction.WIGGLE -> "ডান্স"
        ComedyAction.SKY -> "আকাশ দৃশ্য"
    }

    private fun refreshStatus(note: String) {
        val vState = if (voiceFile != null) "ভয়েস রেডি" else "ভয়েস নেই"
        tvStatus.text = "$note | ক্যারেক্টার $charCount | $vState"
    }

    private fun startRecord() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 902)
            return
        }
        stopPlayerSafe()
        isRecording = true
        val outFile = File(cacheDir, "cartoon_rec_${System.currentTimeMillis()}.m4a")
        voiceFile = outFile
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
        refreshStatus("ভয়েস রেকর্ড হচ্ছে...")
    }

    private fun stopRecord() {
        isRecording = false
        try { mediaRecorder?.stop(); mediaRecorder?.release() } catch (_: Exception) {}
        mediaRecorder = null
        refreshStatus("ভয়েস রেকর্ড সম্পন্ন")
    }

    private fun playVoiceSafe() {
        try {
            stopPlayerSafe()
            val rec = voiceFile
            if (rec == null || !rec.exists() || rec.length() < 300L) {
                Toast.makeText(this, "আগে '🎙️ ভয়েস রেকর্ড' চেপে ভয়েস রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
                refreshStatus("ভয়েস রেকর্ড নেই")
                return
            }
            val mp = MediaPlayer().apply {
                setDataSource(rec.absolutePath)
                setOnCompletionListener {
                    refreshStatus("ভয়েস প্লে শেষ")
                    stopPlayerSafe()
                }
                setOnErrorListener { _, _, _ ->
                    refreshStatus("অডিও প্লে করা যায়নি")
                    stopPlayerSafe()
                    true
                }
                prepare()
                start()
            }
            player = mp
            refreshStatus("ভয়েস প্লে হচ্ছে")
        } catch (_: Exception) {
            stopPlayerSafe()
            Toast.makeText(this, "ভয়েস প্লে করতে সমস্যা হয়েছে", Toast.LENGTH_SHORT).show()
            refreshStatus("প্লেব্যাক এরর")
        }
    }

    private fun stopPlayerSafe() {
        try {
            player?.let {
                if (it.isPlaying) it.stop()
                it.reset()
                it.release()
            }
        } catch (_: Exception) {
        } finally {
            player = null
        }
    }

    private fun exportMp4() {
        if (isRecording) stopRecord()
        stopPlayerSafe()
        stage.triggerAction(ComedyAction.WIGGLE, 1, playSfx = false, durationMs = 4000L)
        Toast.makeText(this, "MP4 তৈরি হচ্ছে...", Toast.LENGTH_SHORT).show()
        refreshStatus("MP4 তৈরি হচ্ছে...")

        Thread {
            val audioFile: File? = if (voiceFile != null && voiceFile!!.exists() && voiceFile!!.length() > 200L) {
                val wav = File(cacheDir, "cartoon_wav_${System.currentTimeMillis()}.wav")
                val m4a = File(cacheDir, "cartoon_aac_${System.currentTimeMillis()}.m4a")
                CartoonAudioUtil.styleVoice(voiceFile!!, wav)
                if (CartoonAudioUtil.wavToAac(wav, m4a)) m4a else voiceFile
            } else null

            val durationMs = if (audioFile != null && audioFile.exists()) {
                MediaPlayer().run {
                    try {
                        setDataSource(audioFile.absolutePath)
                        prepare()
                        duration.coerceAtLeast(3000)
                    } catch (_: Exception) { 4000 } finally { release() }
                }
            } else 4000

            val outMp4 = File(cacheDir, "cartoon_${System.currentTimeMillis()}.mp4")
            val ok = CartoonMp4Encoder.encode(stage, audioFile, outMp4, durationMs)
            stage.clearAction()

            runOnUiThread {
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
        val w = stage.width
        val h = stage.height
        if (w <= 0 || h <= 0) return
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        stage.draw(Canvas(bmp))
        val tmp = File(cacheDir, "cartoon_png_${System.currentTimeMillis()}.png")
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
        stopPlayerSafe()
        stage.clearAction()
        super.onDestroy()
    }
}

// ===== অডিও প্রক্রিয়া (voice style + WAV->AAC) =====
private object CartoonAudioUtil {
    fun styleVoice(srcFile: File, outWav: File): File {
        val rate = 44100
        val pcm = decodeMono(srcFile, rate)
        writeWav(outWav, pcm, rate)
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

// ===== MP4 এনকোডার (stage ক্যাপশন + ভয়েস) =====
private object CartoonMp4Encoder {
    fun encode(view: CartoonStageView, audioFile: File?, outMp4: File, durationMs: Int, w: Int = 720, h: Int = 1280, fps: Int = 24): Boolean {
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

// ===== ক্যার্টুন স্টেজ ক্যানভাস (procedural @ricoanimations স্টাইল) =====
class CartoonStageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private var charCount = 3
    private var action: ComedyAction? = null
    private var actionStart = 0L
    private var actionTarget = 0
    private var actionDur = 1800L
    private var phase = 0f
    private var shake = 0f
    private var slapMark = 0f
    private var flyY = 0f
    private var wiggleX = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.BLACK
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val limb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 16f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val smearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#888888")
        strokeWidth = 14f
        strokeCap = Paint.Cap.ROUND
    }

    init {
        post(object : Runnable {
            override fun run() {
                phase += 0.35f
                val elapsed = System.currentTimeMillis() - actionStart
                if (action != null && elapsed > actionDur) {
                    action = null
                    shake = 0f
                    slapMark = 0f
                    flyY = 0f
                    wiggleX = 0f
                }
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setCharCount(n: Int) {
        charCount = n.coerceIn(1, 3)
        invalidate()
    }

    fun triggerAction(a: ComedyAction, target: Int, playSfx: Boolean = true, durationMs: Long = 1800L) {
        action = a
        actionStart = System.currentTimeMillis()
        actionTarget = target.coerceIn(0, charCount - 1)
        actionDur = durationMs
        shake = 0f
        slapMark = 0f
        flyY = 0f
        wiggleX = 0f
        if (playSfx) {
            when (a) {
                ComedyAction.SLAP -> CartoonSfx.slap()
                ComedyAction.CAP_FLY -> CartoonSfx.whoosh()
                ComedyAction.ARM_SPIN -> CartoonSfx.spin()
                ComedyAction.WIGGLE -> CartoonSfx.boing()
                ComedyAction.SKY -> CartoonSfx.cloud()
            }
        }
        invalidate()
    }

    fun clearAction() {
        action = null
        shake = 0f
        slapMark = 0f
        flyY = 0f
        wiggleX = 0f
        invalidate()
    }

    private fun chars(): List<CartoonChar> = CHAR_PRESETS.take(charCount)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val act = action
        val sky = act == ComedyAction.SKY

        // ব্যাকগ্রাউন্ড
        if (sky) {
            val grad = Paint().apply { shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                Color.parseColor("#AED6F1"), Color.parseColor("#D6EAF8"), TileMode.CLAMP) }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), grad)
        } else {
            canvas.drawColor(Color.parseColor("#B2B5A3"))
            // ভূমি লাইন
            fill.color = Color.parseColor("#9C9A82")
            canvas.drawRect(0f, height * 0.82f, width.toFloat(), height.toFloat(), fill)
        }

        // ক্যামেরা শেক
        if (shake > 0f) {
            val r = Random
            canvas.translate((r.nextInt((shake * 8).toInt()) - (shake * 4).toInt()).toFloat(),
                (r.nextInt((shake * 8).toInt()) - (shake * 4).toInt()).toFloat())
        }

        // মেঘ (আকাশ দৃশ্য)
        if (sky) {
            drawCloud(canvas, width * 0.18f, height * 0.20f, 1.0f)
            drawCloud(canvas, width * 0.55f, height * 0.14f, 1.3f)
            drawCloud(canvas, width * 0.82f, height * 0.24f, 0.9f)
        }

        val groundY = height * 0.82f
        val list = chars()
        val fracs = when (list.size) {
            1 -> floatArrayOf(0.5f)
            2 -> floatArrayOf(0.33f, 0.67f)
            else -> floatArrayOf(0.24f, 0.5f, 0.76f)
        }

        for (i in list.indices) {
            val c = list[i]
            val cx = width * fracs[i]
            var by = groundY
            var wiggle = 0f
            var fly = 0f
            var armSpin = false
            var capSpin = false
            var victim = false
            var attacker = false

            if (act != null && i == actionTarget) {
                when (act) {
                    ComedyAction.CAP_FLY, ComedyAction.ARM_SPIN -> {
                        fly = (sin(phase * 1.6f) * 0.5f + 0.5f) * (groundY * 0.4f)
                        by = groundY - fly
                    }
                    ComedyAction.WIGGLE -> {
                        wiggle = sin(phase * 2f) * 10f
                    }
                    ComedyAction.SKY -> {
                        by = height * 0.55f
                        wiggle = sin(phase * 1.2f) * 6f
                    }
                    ComedyAction.SLAP -> {
                    }
                }
                armSpin = act == ComedyAction.ARM_SPIN
                capSpin = act == ComedyAction.CAP_FLY
            }
            if (act == ComedyAction.SLAP) {
                victim = (i == actionTarget)
                attacker = (i == (actionTarget + 1) % list.size)
            }

            drawChar(canvas, c, cx + wiggle, by, act, phase, i, armSpin, capSpin, victim, attacker)
        }

        // শেক ডিকে
        if (shake > 0f) {
            shake -= 0.08f
            if (shake < 0f) shake = 0f
        }
    }

    private fun drawCloud(canvas: Canvas, x: Float, y: Float, s: Float) {
        fill.color = Color.parseColor("#FFFFFF")
        outline.color = Color.parseColor("#B0BEC5")
        outline.strokeWidth = 3f
        val r = 34f * s
        canvas.drawCircle(x, y, r, fill)
        canvas.drawCircle(x + r, y + r * 0.3f, r * 0.8f, fill)
        canvas.drawCircle(x - r, y + r * 0.3f, r * 0.8f, fill)
        canvas.drawCircle(x + r * 0.3f, y - r * 0.4f, r * 0.7f, fill)
        canvas.drawCircle(x, y, r, outline)
    }

    private fun drawChar(
        canvas: Canvas, c: CartoonChar, cx: Float, groundY: Float,
        act: ComedyAction?, phase: Float, idx: Int, armSpin: Boolean, capSpin: Boolean,
        victim: Boolean, attacker: Boolean
    ) {
        val headR = 46f
        val neckY = groundY - 150f
        val headY = neckY - headR - 6f

        // ব্যাগ/উড়ানো ক্ষেত্রে smear
        if (capSpin || armSpin) {
            smearPaint.alpha = 90
            smearPaint.color = Color.parseColor("#999999")
            val smr = 70f
            val a = phase * 3f
            for (k in 0..2) {
                val ang = a + k * 2.1f
                canvas.drawArc(RectF(cx - smr, headY - smr, cx + smr, headY + smr), ang, 1.2f, false, smearPaint)
            }
            smearPaint.alpha = 255
        }

        // পা (stick)
        limb.color = c.pantsColor
        outline.color = Color.BLACK
        outline.strokeWidth = 6f
        val legSwing = if (act == ComedyAction.WIGGLE) sin(phase * 2f) * 14f else 0f
        drawLimb(canvas, cx - 14f, groundY - 60f, cx - 18f + legSwing, groundY, c.pantsColor)
        drawLimb(canvas, cx + 14f, groundY - 60f, cx + 18f - legSwing, groundY, c.pantsColor)

        // প্যান্ট ব্লক
        fill.color = c.pantsColor
        canvas.drawRoundRect(RectF(cx - 26f, groundY - 70f, cx + 26f, groundY - 8f), 12f, 12f, fill)
        outline.color = Color.BLACK; outline.strokeWidth = 4f
        canvas.drawRoundRect(RectF(cx - 26f, groundY - 70f, cx + 26f, groundY - 8f), 12f, 12f, outline)

        // শার্ট ব্লক (torso)
        fill.color = c.shirtColor
        canvas.drawRoundRect(RectF(cx - 34f, neckY - 8f, cx + 34f, groundY - 68f), 16f, 16f, fill)
        outline.color = Color.BLACK; outline.strokeWidth = 4f
        canvas.drawRoundRect(RectF(cx - 34f, neckY - 8f, cx + 34f, groundY - 68f), 16f, 16f, outline)

        // হাত
        val sY = neckY + 6f
        if (armSpin) {
            // উড়ে যাওয়ার হাত ঘুরা
            val a = phase * 6f
            drawLimb(canvas, cx - 26f, sY, cx - 26f + cos(a) * 40f, sY - 50f, c.skinColor)
            drawLimb(canvas, cx + 26f, sY, cx + 26f + cos(a + PI.toFloat()) * 40f, sY - 50f, c.skinColor)
        } else if (attacker && act == ComedyAction.SLAP) {
            // চড় মারার হাত উঁচু
            val reach = if (sin(phase * 2f) > 0f) 1f else 0.3f
            val hx = cx + 60f
            val hy = headY + 30f - reach * 20f
            drawLimb(canvas, cx + 26f, sY, cx + 40f, sY + 30f, c.skinColor)
            drawLimb(canvas, cx + 40f, sY + 30f, hx, hy, c.skinColor)
            // হাত
            fill.color = c.skinColor
            canvas.drawCircle(hx, hy, 12f, fill)
            outline.color = Color.BLACK; outline.strokeWidth = 4f
            canvas.drawCircle(hx, hy, 12f, outline)
        } else {
            val swing = if (act == ComedyAction.WIGGLE) sin(phase * 2f) * 12f else sin(phase) * 4f
            drawLimb(canvas, cx - 26f, sY, cx - 40f, sY + 50f + swing, c.skinColor)
            drawLimb(canvas, cx + 26f, sY, cx + 40f, sY + 50f - swing, c.skinColor)
        }

        // মাথা
        fill.color = c.skinColor
        canvas.drawCircle(cx, headY, headR, fill)
        outline.color = Color.BLACK; outline.strokeWidth = 6f
        canvas.drawCircle(cx, headY, headR, outline)

        // ক্যাপ (হেলিকপ্টার ওড়া)
        if (capSpin) {
            val a = phase * 8f
            fill.color = Color.parseColor("#C62828")
            canvas.save()
            canvas.translate(cx, headY - headR - 6f)
            canvas.rotate((a * 180f / PI).toFloat())
            canvas.drawOval(RectF(-40f, -10f, 40f, 10f), fill)
            canvas.restore()
            outline.color = Color.parseColor("#7f0000"); outline.strokeWidth = 3f
            canvas.drawCircle(cx, headY - headR - 6f, 6f, outline)
        }

        // চুল
        fill.color = c.hairColor
        canvas.drawArc(RectF(cx - headR, headY - headR, cx + headR, headY + 4f), 180f, 180f, true, fill)

        // চোখ
        val lookX = if (victim) 3f else (if (attacker) -3f else cos(phase) * 2f)
        fill.color = Color.WHITE
        canvas.drawCircle(cx - 16f, headY - 6f, 14f, fill)
        canvas.drawCircle(cx + 16f, headY - 6f, 14f, fill)
        outline.color = Color.BLACK; outline.strokeWidth = 3f
        canvas.drawCircle(cx - 16f, headY - 6f, 14f, outline)
        canvas.drawCircle(cx + 16f, headY - 6f, 14f, outline)
        fill.color = Color.BLACK
        canvas.drawCircle(cx - 16f + lookX, headY - 6f, 6f, fill)
        canvas.drawCircle(cx + 16f + lookX, headY - 6f, 6f, fill)

        // ভ্রু
        outline.color = c.hairColor; outline.strokeWidth = 5f
        val browAng = if (victim) 0.5f else (if (attacker) -0.5f else 0f)
        canvas.drawLine(cx - 26f, headY - 22f - browAng * 8f, cx - 8f, headY - 20f + browAng * 6f, outline)
        canvas.drawLine(cx + 8f, headY - 20f + browAng * 6f, cx + 26f, headY - 22f - browAng * 8f, outline)

        // নাক
        fill.color = Color.parseColor("#E0AC69")
        canvas.drawOval(RectF(cx - 5f, headY + 2f, cx + 5f, headY + 12f), fill)
        outline.color = Color.BLACK; outline.strokeWidth = 3f
        canvas.drawOval(RectF(cx - 5f, headY + 2f, cx + 5f, headY + 12f), outline)

        // ঠোঁট (আবেগ অনুযায়ী)
        outline.color = Color.BLACK; outline.strokeWidth = 4f
        if (victim) {
            // অবাক/ও খোলা মুখ
            fill.color = Color.parseColor("#880E4F")
            canvas.drawOval(RectF(cx - 14f, headY + 18f, cx + 14f, headY + 36f), fill)
            outline.strokeWidth = 3f
            canvas.drawOval(RectF(cx - 14f, headY + 18f, cx + 14f, headY + 36f), outline)
        } else if (attacker) {
            // হাসি/দাড়া
            fill.color = Color.WHITE
            canvas.drawRoundRect(RectF(cx - 14f, headY + 20f, cx + 14f, headY + 30f), 6f, 6f, fill)
            outline.strokeWidth = 3f
            canvas.drawArc(RectF(cx - 14f, headY + 22f, cx + 14f, headY + 34f), 0f, 180f, false, outline)
        } else {
            // স্বাভাবিক হাসি
            canvas.drawArc(RectF(cx - 14f, headY + 22f, cx + 14f, headY + 34f), 0f, 180f, false, outline)
        }

        // গালে # দাগ (চড় খেলে)
        if (victim && act == ComedyAction.SLAP) {
            val markA = slapMark.coerceIn(0f, 1f)
            if (markA > 0f) {
                outline.color = Color.parseColor("#E53935")
                outline.strokeWidth = 7f
                outline.alpha = (markA * 255).toInt().coerceIn(0, 255)
                val mx = cx + 22f
                val my = headY + 10f
                canvas.drawLine(mx - 12f, my - 12f, mx + 12f, my + 12f, outline)
                canvas.drawLine(mx + 12f, my - 12f, mx - 12f, my + 12f, outline)
                canvas.drawLine(mx - 12f, my, mx + 12f, my, outline)
                canvas.drawLine(mx, my - 12f, mx, my + 12f, outline)
                outline.alpha = 255
            }
        }

        // চড় মারার সময় শেক + # দাগ ফেড
        if (act == ComedyAction.SLAP && victim) {
            val t = (phase % 3f) / 3f
            if (t < 0.3f) {
                slapMark = 1f
                shake = 0.5f
            } else {
                slapMark = (1f - (t - 0.3f) / 0.7f).coerceIn(0f, 1f)
                shake = slapMark * 0.5f
            }
        }
    }

    private fun drawLimb(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
        limb.color = color
        canvas.drawLine(x1, y1, x2, y2, limb)
        outline.color = Color.BLACK
        outline.strokeWidth = 5f
        canvas.drawLine(x1, y1, x2, y2, outline)
    }
}
