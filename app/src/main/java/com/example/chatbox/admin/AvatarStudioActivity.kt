package com.example.chatbox.admin

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.media.*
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class AvatarChar(
    val name: String,
    val skin: Int,
    val shirt: Int,
    val pants: Int,
    val hairType: Int // 0=spiky, 1=hair, 2=cap, 3=girl
)

data class VoiceStyle(
    val name: String,
    val pitch: Float,
    val rate: Float
)

enum class MouthState { SMILE, TEETH, OPEN, ROUND_O, CLOSED_M }
enum class PoseState { IDLE, HIPS, SHRUG, POINT }

class AvatarStudioActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var avatarCanvas: CartoonStageView
    private lateinit var etText: EditText
    private lateinit var tvStatus: TextView
    private lateinit var btnMic: Button
    private lateinit var btnSave: Button
    private lateinit var btnBg: Button

    private var tts: TextToSpeech? = null
    private var isRecording = false
    private var recorder: MediaRecorder? = null
    private var audioReader: AudioRecord? = null
    private var recordedAudioFile: File? = null
    private var bgMode = 0 // 0=PNG Grid, 1=Green Screen, 2=Scene

    private var currentVoice = VoiceStyle("Neutral", 1.0f, 0.95f)

    private val voices = listOf(
        VoiceStyle("Neutral", 1.00f, 0.95f),
        VoiceStyle("Boy", 1.15f, 1.00f),
        VoiceStyle("Girl", 1.32f, 1.02f),
        VoiceStyle("দাদু", 0.70f, 0.82f),
        VoiceStyle("Cartoon", 1.45f, 1.12f)
    )

    // ১৫টি কার্টুন ক্যারেক্টার
    private val chars = listOf(
        AvatarChar("জহির", Color.parseColor("#F5CBA7"), Color.parseColor("#E53935"), Color.parseColor("#283593"), 0),
        AvatarChar("সায়রা", Color.parseColor("#FAD7A0"), Color.parseColor("#D81B60"), Color.parseColor("#4A148C"), 3),
        AvatarChar("দাদু", Color.parseColor("#EDBB99"), Color.parseColor("#ECEFF1"), Color.parseColor("#455A64"), 0),
        AvatarChar("পুলিশ", Color.parseColor("#E0AC69"), Color.parseColor("#154360"), Color.parseColor("#0B2545"), 2),
        AvatarChar("ডাক্তার", Color.parseColor("#FFE0B2"), Color.WHITE, Color.parseColor("#00695C"), 1),
        AvatarChar("মামা", Color.parseColor("#C68642"), Color.parseColor("#EF6C00"), Color.parseColor("#2E7D32"), 2),
        AvatarChar("রোবট", Color.parseColor("#B0BEC5"), Color.parseColor("#37474F"), Color.parseColor("#263238"), 0),
        AvatarChar("স্যার", Color.parseColor("#F1C27D"), Color.parseColor("#5D4037"), Color.parseColor("#3E2723"), 1),
        AvatarChar("জোকার", Color.parseColor("#F5CBA7"), Color.parseColor("#FDD835"), Color.parseColor("#C62828"), 0),
        AvatarChar("বস", Color.parseColor("#E0AC69"), Color.parseColor("#212121"), Color.BLACK, 1),
        AvatarChar("ছাত্র", Color.parseColor("#FFE0B2"), Color.parseColor("#43A047"), Color.parseColor("#1565C0"), 1),
        AvatarChar("হিরো", Color.parseColor("#F5CBA7"), Color.parseColor("#D50000"), Color.parseColor("#0D47A1"), 1),
        AvatarChar("চাচা", Color.parseColor("#D7A98C"), Color.parseColor("#00838F"), Color.parseColor("#37474F"), 0),
        AvatarChar("ভাবী", Color.parseColor("#FAD7A0"), Color.parseColor("#8E24AA"), Color.parseColor("#311B92"), 3),
        AvatarChar("পিচ্চি", Color.parseColor("#FFE0B2"), Color.parseColor("#FF7043"), Color.parseColor("#1E88E5"), 0)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        // রুট লেআউট: সব বাটন এক স্ক্রিনে ফিট করার জন্য weight ব্যবহার করা হয়েছে
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121216"))
            setPadding(16, 72, 16, 16)
        }

        // ১. কমপ্যাক্ট ক্যারেক্টার বার (১৫টি ক্যারেক্টার)
        val charScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val charRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chars.forEach { ch ->
            val b = Button(this).apply {
                text = ch.name
                textSize = 11f
                setPadding(18, 4, 18, 4)
                minimumHeight = 0
                minHeight = 0
                setBackgroundColor(Color.parseColor("#262630"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(4, 0, 4, 0) }
                setOnClickListener {
                    avatarCanvas.setChar(ch)
                    tvStatus.text = "ক্যারেক্টার: ${ch.name}"
                }
            }
            charRow.addView(b)
        }
        charScroll.addView(charRow)
        root.addView(charScroll)

        // ২. কমপ্যাক্ট ভয়েস প্রিসেট বার
        val voiceScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 6, 0, 6)
        }
        val voiceRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        voices.forEach { v ->
            val vb = Button(this).apply {
                text = v.name
                textSize = 11f
                setPadding(18, 4, 18, 4)
                minimumHeight = 0
                minHeight = 0
                setBackgroundColor(if (v.name == currentVoice.name) Color.parseColor("#00897B") else Color.parseColor("#262630"))
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(4, 0, 4, 0) }
                setOnClickListener {
                    currentVoice = v
                    tts?.setPitch(v.pitch)
                    tts?.setSpeechRate(v.rate)
                    for (i in 0 until voiceRow.childCount) {
                        val child = voiceRow.getChildAt(i) as Button
                        child.setBackgroundColor(
                            if (child.text == v.name) Color.parseColor("#00897B") else Color.parseColor("#262630")
                        )
                    }
                    tvStatus.text = "ভয়েস: ${v.name}"
                }
            }
            voiceRow.addView(vb)
        }
        voiceScroll.addView(voiceRow)
        root.addView(voiceScroll)

        // ৩. মাঝখানের বড় অ্যানিমেশন ক্যানভাস (weight = 1f হওয়ায় বাকি সব জায়গা নেবে)
        avatarCanvas = CartoonStageView(this).apply {
            setChar(chars[0])
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(avatarCanvas)

        // ৪. স্ট্যাটাস টেক্সট
        tvStatus = TextView(this).apply {
            text = "লিখে 'বলো' চাপুন অথবা 'ভয়েস' রেকর্ড করে 'সেভ MP4' চাপুন"
            setTextColor(Color.parseColor("#81C784"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 6)
        }
        root.addView(tvStatus)

        // ৫. টেক্সট ইনপুট + বলো বাটন
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        etText = EditText(this).apply {
            hint = "কিরে জহির কি খবর?"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 14f
            setBackgroundColor(Color.parseColor("#22222A"))
            setPadding(16, 12, 16, 12)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSpeak = Button(this).apply {
            text = "🗣️ বলো"
            setBackgroundColor(Color.parseColor("#1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener { speakTextLive() }
        }
        inputRow.addView(etText)
        inputRow.addView(btnSpeak)
        root.addView(inputRow)

        // ৬. নিচের ৩টি প্রধান বাটন (নিজের ভয়েস | ব্যাকগ্রাউন্ড | সেভ MP4) - সবসময় দৃশ্যমান
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        }

        btnMic = Button(this).apply {
            text = "🎙️ ভয়েস"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { if (!isRecording) startMic() else stopMic() }
        }

        btnBg = Button(this).apply {
            text = "🖼️ BG: PNG"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#546E7A"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(8, 0, 8, 0) }
            setOnClickListener {
                bgMode = (bgMode + 1) % 3
                avatarCanvas.setBgMode(bgMode)
                text = when (bgMode) {
                    0 -> "🖼️ BG: PNG"
                    1 -> "🟩 BG: Green"
                    else -> "🏙️ BG: Scene"
                }
            }
        }

        btnSave = Button(this).apply {
            text = "⬇️ সেভ MP4"
            textSize = 12f
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { exportMp4Now() }
        }

        bottomRow.addView(btnMic)
        bottomRow.addView(btnBg)
        bottomRow.addView(btnSave)
        root.addView(bottomRow)

        setContentView(root)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("bn", "BD"))
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.US
            }
            tts?.setPitch(currentVoice.pitch)
            tts?.setSpeechRate(currentVoice.rate)
        }
    }

    private fun speakTextLive() {
        val text = etText.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "আগে কিছু লিখুন!", Toast.LENGTH_SHORT).show()
            return
        }
        // নতুন টেক্সট দিলে আগের মাইক অডিও ক্লিয়ার করা যাতে টেক্সটই এক্সপোর্ট হয়
        recordedAudioFile = null
        tts?.setPitch(currentVoice.pitch)
        tts?.setSpeechRate(currentVoice.rate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "LIVE_SPEAK")

        tvStatus.text = "🗣️ কথা বলছে..."
        val pose = if (text.contains("?") || text.contains("কি")) PoseState.SHRUG else PoseState.POINT
        avatarCanvas.setPose(pose)

        val delay = (80f / currentVoice.rate).toLong().coerceIn(50L, 130L)
        Thread {
            for (ch in text) {
                val m = when (ch.lowercaseChar()) {
                    ' ', '.', ',' -> MouthState.SMILE
                    'o', 'u', 'ও', 'উ', 'ো', 'ু' -> MouthState.ROUND_O
                    'm', 'b', 'p', 'ম', 'ব', 'প', 'ভ', 'ফ' -> MouthState.CLOSED_M
                    'e', 'i', 'এ', 'ই', 'ে', 'ি', 'স', 'শ' -> MouthState.TEETH
                    else -> MouthState.OPEN
                }
                runOnUiThread { avatarCanvas.animateStep(if (ch == ' ') 0.1f else 0.9f, m) }
                Thread.sleep(delay)
            }
            runOnUiThread {
                avatarCanvas.animateStep(0f, MouthState.SMILE)
                avatarCanvas.setPose(PoseState.IDLE)
                tvStatus.text = "✅ বলা শেষ! এখন '⬇️ সেভ MP4' চাপুন"
            }
        }.start()
    }

    private fun startMic() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 401)
            return
        }
        isRecording = true
        btnMic.text = "⏹️ থামুন"
        tvStatus.text = "🔴 ভয়েস রেকর্ড হচ্ছে..."

        val outM4a = File(cacheDir, "mic_voice_${System.currentTimeMillis()}.m4a")
        recordedAudioFile = outM4a

        recorder = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()).apply {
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
        audioReader = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf).apply {
            startRecording()
        }

        Thread {
            val buf = ShortArray(minBuf)
            var t = 0
            while (isRecording) {
                val n = audioReader?.read(buf, 0, minBuf) ?: 0
                if (n > 0) {
                    var sum = 0L
                    for (i in 0 until n) sum += abs(buf[i].toInt())
                    val amp = ((sum / n) / 2500f).coerceIn(0f, 1.2f)
                    val m = when {
                        amp < 0.08f -> MouthState.SMILE
                        amp < 0.30f -> MouthState.CLOSED_M
                        amp < 0.60f -> MouthState.TEETH
                        amp < 0.85f -> MouthState.OPEN
                        else -> MouthState.ROUND_O
                    }
                    t++
                    runOnUiThread {
                        if (amp > 0.25f && t % 28 == 0) {
                            avatarCanvas.setPose(listOf(PoseState.HIPS, PoseState.SHRUG, PoseState.POINT).random())
                        }
                        avatarCanvas.animateStep(amp, m)
                    }
                }
                Thread.sleep(30)
            }
        }.start()
    }

    private fun stopMic() {
        isRecording = false
        btnMic.text = "🎙️ ভয়েস"
        avatarCanvas.animateStep(0f, MouthState.SMILE)
        avatarCanvas.setPose(PoseState.IDLE)
        try { recorder?.stop(); recorder?.release() } catch (_: Exception) {}
        recorder = null
        try { audioReader?.stop(); audioReader?.release() } catch (_: Exception) {}
        audioReader = null
        tvStatus.text = "✅ ভয়েস রেকর্ড হয়েছে! এখন '⬇️ সেভ MP4' চাপুন"
    }

    private fun exportMp4Now() {
        if (isRecording) stopMic()
        val script = etText.text.toString().trim()
        val micFile = recordedAudioFile

        if ((micFile == null || !micFile.exists()) && script.isEmpty()) {
            Toast.makeText(this, "আগে টেক্সট লিখুন অথবা ভয়েস রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
            return
        }

        btnSave.isEnabled = false
        tvStatus.text = "⏳ ভয়েসসহ MP4 ভিডিও তৈরি হচ্ছে..."

        Thread {
            // ১. অডিও ফাইল প্রস্তুত করা (মাইক M4A অথবা TTS WAV -> AAC M4A রূপান্তর)
            val aacAudioFile: File? = if (micFile != null && micFile.exists() && micFile.length() > 300L) {
                micFile
            } else {
                synthesizeTtsToAacM4a(script)
            }

            val durationMs = if (aacAudioFile != null && aacAudioFile.exists()) {
                val mp = MediaPlayer()
                try {
                    mp.setDataSource(aacAudioFile.absolutePath)
                    mp.prepare()
                    mp.duration.coerceAtLeast(1500)
                } catch (_: Exception) {
                    2500
                } finally {
                    mp.release()
                }
            } else {
                (script.length * 85).coerceIn(2000, 12000)
            }

            val finalMp4 = File(cacheDir, "avatar_out_${System.currentTimeMillis()}.mp4")
            val ok = buildMp4WithAacAudio(avatarCanvas, aacAudioFile, finalMp4, durationMs, script)

            runOnUiThread {
                btnSave.isEnabled = true
                if (ok && finalMp4.exists() && finalMp4.length() > 1000L) {
                    saveToGallery(finalMp4)
                    tvStatus.text = "🎉 ভয়েসসহ MP4 গ্যালারিতে (Movies/AvatarStudio) সেভ হয়েছে!"
                } else {
                    tvStatus.text = "⚠️ ভিডিও সেভ ব্যর্থ হয়েছে, আবার চেষ্টা করুন"
                }
            }
        }.start()
    }

    // TTS টেক্সটকে প্রথমে WAV এবং তারপর MediaMuxer-কম্প্যাটিবল AAC (.m4a)-এ রূপান্তর
    private fun synthesizeTtsToAacM4a(text: String): File? {
        val engine = tts ?: return null
        val wavFile = File(cacheDir, "tts_raw_${System.currentTimeMillis()}.wav")
        val m4aFile = File(cacheDir, "tts_aac_${System.currentTimeMillis()}.m4a")
        val latch = CountDownLatch(1)
        var done = false

        engine.setPitch(currentVoice.pitch)
        engine.setSpeechRate(currentVoice.rate)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                done = wavFile.exists() && wavFile.length() > 100L
                latch.countDown()
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                latch.countDown()
            }
        })

        val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "EXPORT_TTS") }
        if (engine.synthesizeToFile(text, params, wavFile, "EXPORT_TTS") != TextToSpeech.SUCCESS) return null
        latch.await(15, TimeUnit.SECONDS)
        if (!done) return null

        return if (convertWavToAacM4a(wavFile, m4aFile)) m4aFile else null
    }

    // WAV PCM -> AAC M4A এনকোডার (যাতে MediaMuxer ১০০% অডিও সাপোর্ট করে)
    private fun convertWavToAacM4a(wavFile: File, m4aFile: File): Boolean {
        return try {
            val bytes = wavFile.readBytes()
            if (bytes.size <= 44) return false
            val sampleRate = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 48000)
            val channels = ByteBuffer.wrap(bytes, 22, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceIn(1, 2)
            val pcmData = bytes.copyOfRange(44, bytes.size)

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }

            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            val muxer = MediaMuxer(m4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIdx = -1
            var muxerStarted = false
            val info = MediaCodec.BufferInfo()

            var offset = 0
            var ptsUs = 0L
            val bytesPerSample = 2 * channels
            var inputDone = false

            while (true) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        if (offset >= pcmData.size) {
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val chunk = minOf(inBuf.capacity(), pcmData.size - offset)
                            inBuf.put(pcmData, offset, chunk)
                            codec.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                            offset += chunk
                            val samples = chunk / bytesPerSample
                            ptsUs += (samples * 1_000_000L) / sampleRate
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    trackIdx = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                } else if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    if (info.size > 0 && muxerStarted) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        muxer.writeSampleData(trackIdx, outBuf, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }

            codec.stop(); codec.release()
            if (muxerStarted) muxer.stop()
            muxer.release()
            m4aFile.exists() && m4aFile.length() > 100L
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun buildMp4WithAacAudio(
        view: CartoonStageView,
        aacFile: File?,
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

            var audioFmt: MediaFormat? = null
            var extAudioTrack = -1
            if (aacFile != null && aacFile.exists()) {
                extractor = MediaExtractor().apply { setDataSource(aacFile.absolutePath) }
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                        extAudioTrack = i
                        audioFmt = f
                        break
                    }
                }
            }

            var vTrack = -1
            var aTrack = -1
            var started = false
            val info = MediaCodec.BufferInfo()
            val totalFrames = ((durationMs / 1000f) * fps).toInt().coerceAtLeast(20)

            for (frame in 0 until totalFrames) {
                val prog = frame.toFloat() / totalFrames
                val idx = (prog * script.length).toInt().coerceIn(0, (script.length - 1).coerceAtLeast(0))
                val c = script.getOrElse(idx) { 'a' }
                val mouth = when (c.lowercaseChar()) {
                    ' ', '.', ',' -> MouthState.SMILE
                    'o', 'u', 'ও', 'উ', 'ো', 'ু' -> MouthState.ROUND_O
                    'm', 'b', 'p', 'ম', 'ব', 'প' -> MouthState.CLOSED_M
                    'e', 'i', 'এ', 'ই', 'ে', 'ি' -> MouthState.TEETH
                    else -> MouthState.OPEN
                }
                val pose = when {
                    prog < 0.35f -> PoseState.POINT
                    prog < 0.70f -> PoseState.HIPS
                    else -> PoseState.SHRUG
                }

                val latch = CountDownLatch(1)
                val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(360), view.height.coerceAtLeast(640), Bitmap.Config.ARGB_8888)
                view.post {
                    view.setPose(pose)
                    view.animateStep(abs(sin(frame * 0.45f)).coerceAtLeast(0.35f), mouth)
                    view.draw(Canvas(bmp))
                    latch.countDown()
                }
                latch.await(250, TimeUnit.MILLISECONDS)

                val s = surface ?: break
                val sc = s.lockCanvas(null)
                try {
                    sc.drawColor(Color.BLACK)
                    val scale = minOf(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    sc.drawBitmap(bmp, null, RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), null)
                } finally {
                    s.unlockCanvasAndPost(sc)
                    bmp.recycle()
                }

                while (true) {
                    val st = codec.dequeueOutputBuffer(info, 5_000)
                    if (st == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED && !started) {
                        vTrack = muxer.addTrack(codec.outputFormat)
                        if (audioFmt != null) aTrack = muxer.addTrack(audioFmt)
                        muxer.start()
                        started = true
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
                    ai.presentationTimeUs = extractor.sampleTime
                    ai.flags = extractor.sampleFlags
                    muxer.writeSampleData(aTrack, ab, ai)
                    extractor.advance()
                }
            }

            view.post { view.animateStep(0f, MouthState.SMILE); view.setPose(PoseState.IDLE) }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { extractor?.release() } catch (_: Exception) {}
            try { codec?.stop(); codec?.release() } catch (_: Exception) {}
            try { surface?.release() } catch (_: Exception) {}
            try { muxer?.stop(); muxer?.release() } catch (_: Exception) {}
        }
    }

    private fun saveToGallery(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "Avatar_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AvatarStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { it.copyTo(out) } }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        }
        Toast.makeText(this, "ভয়েসসহ MP4 ভিডিও গ্যালারিতে সেভ হয়েছে!", Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        tts?.stop(); tts?.shutdown()
        super.onDestroy()
    }
}

class CartoonStageView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var char: AvatarChar? = null
    private var amp = 0f
    private var mouth = MouthState.SMILE
    private var pose = PoseState.IDLE
    private var bgMode = 0
    private var tick = 0f
    private var blinkCount = 0
    private var blink = false

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    init {
        post(object : Runnable {
            override fun run() {
                tick += 0.14f
                blinkCount++
                blink = blinkCount in 90..95
                if (blinkCount > 95) blinkCount = 0
                invalidate()
                postDelayed(this, 30)
            }
        })
    }

    fun setChar(c: AvatarChar) { char = c; invalidate() }
    fun setPose(p: PoseState) { pose = p }
    fun setBgMode(m: Int) { bgMode = m; invalidate() }
    fun animateStep(a: Float, m: MouthState) { amp = a; mouth = m; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = char ?: return

        when (bgMode) {
            0 -> {
                val p1 = Paint().apply { color = Color.parseColor("#24242C") }
                val p2 = Paint().apply { color = Color.parseColor("#2F2F3A") }
                val sz = 36
                for (y in 0 until height step sz) for (x in 0 until width step sz) {
                    canvas.drawRect(x.toFloat(), y.toFloat(), (x + sz).toFloat(), (y + sz).toFloat(),
                        if (((x / sz) + (y / sz)) % 2 == 0) p1 else p2)
                }
            }
            1 -> canvas.drawColor(Color.parseColor("#00FF00"))
            2 -> {
                val p = Paint()
                p.color = Color.parseColor("#64B5F6"); canvas.drawRect(0f, 0f, width.toFloat(), height * 0.4f, p)
                p.color = Color.parseColor("#C66B5B"); canvas.drawRect(0f, height * 0.4f, width.toFloat(), height * 0.6f, p)
                p.color = Color.parseColor("#9FA8DA"); canvas.drawRect(0f, height * 0.6f, width.toFloat(), height.toFloat(), p)
            }
        }

        val cx = width / 2f
        val groundY = height * 0.86f
        val knee = if (amp > 0.08f) abs(sin(tick * 2.2f)) * 16f * amp else sin(tick * 0.7f) * 3f
        val hipY = groundY - 140f + knee
        val shY = hipY - 130f + knee * 0.3f
        val headY = shY - 88f

        // পা ও জুতা
        fill.color = c.skin
        for (s in listOf(-1, 1)) {
            val hx = cx + s * 34f; val fx = cx + s * 44f
            path.reset(); path.moveTo(hx - 12f, hipY); path.quadTo(hx + s * knee, (hipY + groundY) / 2f, fx - 12f, groundY - 22f)
            path.lineTo(fx + 12f, groundY - 22f); path.quadTo(hx + s * knee, (hipY + groundY) / 2f, hx + 12f, hipY); path.close()
            canvas.drawPath(path, fill); canvas.drawPath(path, stroke)
        }
        fill.color = Color.parseColor("#6D4C41")
        canvas.drawRoundRect(RectF(cx - 105f, groundY - 38f, cx - 22f, groundY + 4f), 22f, 22f, fill)
        canvas.drawRoundRect(RectF(cx - 105f, groundY - 38f, cx - 22f, groundY + 4f), 22f, 22f, stroke)
        canvas.drawRoundRect(RectF(cx + 22f, groundY - 38f, cx + 105f, groundY + 4f), 22f, 22f, fill)
        canvas.drawRoundRect(RectF(cx + 22f, groundY - 38f, cx + 105f, groundY + 4f), 22f, 22f, stroke)

        // হাত ও গ্লাভস
        val wave = if (amp > 0.05f) sin(tick * 2.5f) * 14f * amp else sin(tick) * 3f
        for (s in listOf(-1, 1)) {
            val sx = cx + s * 58f; val sy = shY + 14f
            val (ex, ey, hx, hy) = when (pose) {
                PoseState.HIPS -> listOf(cx + s * 115f, shY + 65f, cx + s * 68f, hipY - 4f)
                PoseState.SHRUG -> listOf(cx + s * 105f, shY + 55f, cx + s * 150f, shY + 35f - abs(wave))
                PoseState.POINT -> if (s == 1) listOf(cx + 105f, shY + 25f, cx + 135f, shY - 22f + wave) else listOf(cx - 82f, shY + 75f, cx - 78f, hipY + 30f)
                PoseState.IDLE -> listOf(cx + s * 84f, shY + 78f, cx + s * 78f, hipY + 38f + wave * 0.3f)
            }
            fill.color = c.skin
            path.reset(); path.moveTo(sx, sy - 9f); path.quadTo(ex, ey - 9f, hx, hy - 8f)
            path.lineTo(hx, hy + 8f); path.quadTo(ex, ey + 9f, sx, sy + 9f); path.close()
            canvas.drawPath(path, fill); canvas.drawPath(path, stroke)
            fill.color = Color.WHITE
            canvas.drawCircle(hx, hy, 21f, fill); canvas.drawCircle(hx, hy, 21f, stroke)
        }

        // শর্টস ও শার্ট
        fill.color = c.pants
        canvas.drawRoundRect(RectF(cx - 58f, hipY - 24f, cx + 58f, hipY + 34f), 16f, 16f, fill)
        canvas.drawRoundRect(RectF(cx - 58f, hipY - 24f, cx + 58f, hipY + 34f), 16f, 16f, stroke)

        fill.color = c.shirt
        path.reset(); path.moveTo(cx - 58f, shY + 10f); path.lineTo(cx - 20f, shY); path.lineTo(cx, shY + 36f)
        path.lineTo(cx + 20f, shY); path.lineTo(cx + 58f, shY + 10f); path.lineTo(cx + 62f, hipY - 10f); path.lineTo(cx - 62f, hipY - 10f); path.close()
        canvas.drawPath(path, fill); canvas.drawPath(path, stroke)

        // মাথা ও মুখ
        fill.color = c.skin
        canvas.drawCircle(cx - 74f, headY + 8f, 16f, fill); canvas.drawCircle(cx - 74f, headY + 8f, 16f, stroke)
        val hRect = RectF(cx - 74f, headY - 74f, cx + 74f, headY + 72f)
        canvas.drawOval(hRect, fill); canvas.drawOval(hRect, stroke)

        if (c.hairType == 0) {
            for (i in -3..3) canvas.drawLine(cx + i * 16f, headY - 68f, cx + i * 19f, headY - 94f, stroke)
        } else if (c.hairType == 2) {
            fill.color = Color.parseColor("#1A237E")
            canvas.drawArc(cx - 76f, headY - 78f, cx + 76f, headY - 16f, 180f, 180f, true, fill)
            canvas.drawRect(cx - 76f, headY - 48f, cx + 96f, headY - 36f, fill)
        } else {
            fill.color = Color.parseColor("#212121")
            canvas.drawArc(cx - 76f, headY - 78f, cx + 76f, headY - 8f, 180f, 180f, true, fill)
        }

        val eyeY = headY - 12f
        val lx = if (amp > 0.1f) cos(tick) * 5f else 3f
        for (s in listOf(-1, 1)) {
            val ex = cx + s * 24f
            if (blink) {
                fill.color = c.skin; canvas.drawCircle(ex, eyeY, 19f, fill); canvas.drawCircle(ex, eyeY, 19f, stroke)
                canvas.drawLine(ex - 18f, eyeY, ex + 18f, eyeY, stroke)
            } else {
                fill.color = Color.WHITE; canvas.drawCircle(ex, eyeY, 19f, fill); canvas.drawCircle(ex, eyeY, 19f, stroke)
                fill.color = Color.BLACK; canvas.drawCircle(ex + lx, eyeY - 2f, 6f, fill)
            }
        }
        canvas.drawArc(cx - 5f, headY + 2f, cx + 12f, headY + 20f, -60f, 160f, false, stroke)

        val mY = headY + 38f
        when (mouth) {
            MouthState.SMILE -> canvas.drawArc(cx - 24f, mY - 12f, cx + 26f, mY + 10f, 15f, 150f, false, stroke)
            MouthState.CLOSED_M -> canvas.drawLine(cx - 22f, mY, cx + 22f, mY, stroke)
            MouthState.TEETH -> {
                fill.color = Color.WHITE
                val r = RectF(cx - 26f, mY - 10f, cx + 26f, mY + 10f)
                canvas.drawRoundRect(r, 10f, 10f, fill); canvas.drawRoundRect(r, 10f, 10f, stroke)
                canvas.drawLine(cx - 24f, mY, cx + 24f, mY, stroke)
            }
            MouthState.OPEN -> {
                fill.color = Color.parseColor("#6A1B29")
                val r = RectF(cx - 26f, mY - 14f, cx + 26f, mY + 18f)
                canvas.drawRoundRect(r, 16f, 16f, fill)
                fill.color = Color.parseColor("#FF7070")
                canvas.drawArc(cx - 16f, mY, cx + 16f, mY + 20f, 180f, 180f, true, fill)
                canvas.drawRoundRect(r, 16f, 16f, stroke)
            }
            MouthState.ROUND_O -> {
                fill.color = Color.parseColor("#6A1B29")
                canvas.drawOval(cx - 14f, mY - 12f, cx + 14f, mY + 16f, fill)
                canvas.drawOval(cx - 14f, mY - 12f, cx + 14f, mY + 16f, stroke)
            }
        }
    }
}
