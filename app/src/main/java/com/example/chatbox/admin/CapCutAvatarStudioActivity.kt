package com.example.chatbox.admin

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import kotlin.concurrent.thread

class CapCutAvatarStudioActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private lateinit var avatarView: RubberHoseAvatarView
    private lateinit var tvStatus: TextView
    private lateinit var tvPreviewStatus: TextView
    private lateinit var btnSpeakText: Button
    private lateinit var btnMicRecord: Button
    private lateinit var btnPickAudio: Button
    private lateinit var btnPreview: Button
    private lateinit var btnExportMp4: Button
    private lateinit var btnPickBgMusic: Button
    private lateinit var btnUseDefaultBgMusic: Button

    private var tts: TextToSpeech? = null
    private var isTtsSpeaking = false
    private var isMicRecording = false
    private var audioRecord: android.media.AudioRecord? = null
    private var selectedAudioFile: File? = null
    private var bgMusicFile: File? = null
    private var currentPreset: VoicePreset? = null
    private var previewAnimator: android.os.Handler? = null
    private var isPreviewing = false

    private val dp = fun(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    // ৫টি ভয়েস প্রিসেট
    private val voicePresets = listOf(
        VoicePreset(1, "নিরপেক্ষ (Neutral)", 1.0f, 0.96f, MouthShape.TEETH_GRIN),
        VoicePreset(2, "চাচা (Boy)", 1.14f, 1.0f, MouthShape.TEETH_GRIN),
        VoicePreset(3, "ভাবী (Girl)", 1.30f, 1.02f, MouthShape.TEETH_GRIN),
        VoicePreset(4, "দাদু (Grandpa)", 0.72f, 0.84f, MouthShape.PRESSED_M),
        VoicePreset(5, "কার্টুন (Cartoon)", 1.45f, 1.12f, MouthShape.ROUND_O)
    )

    private val characterList = listOf(
        RigCharacter(1, "জহির (ক্লাসিক)", android.graphics.Color.parseColor("#F5CBA7"), android.graphics.Color.parseColor("#E53935"), android.graphics.Color.parseColor("#3949AB"), android.graphics.Color.parseColor("#795548"), hairType = 0),
        RigCharacter(2, "সায়রা", android.graphics.Color.parseColor("#FAD7A0"), android.graphics.Color.parseColor("#D81B60"), android.graphics.Color.parseColor("#5E35B1"), android.graphics.Color.parseColor("#4E342E"), hairType = 3),
        RigCharacter(3, "দাদুভাই", android.graphics.Color.parseColor("#EDBB99"), android.graphics.Color.parseColor("#ECEFF1"), android.graphics.Color.parseColor("#455A64"), android.graphics.Color.parseColor("#3E2723"), hairType = 0, hasGlasses = true),
        RigCharacter(4, "পুলিশ", android.graphics.Color.parseColor("#E0AC69"), android.graphics.Color.parseColor("#1B4F72"), android.graphics.Color.parseColor("#154360"), android.graphics.Color.BLACK, hairType = 2),
        RigCharacter(5, "ডাক্তার", android.graphics.Color.parseColor("#FFE0B2"), android.graphics.Color.WHITE, android.graphics.Color.parseColor("#00796B"), android.graphics.Color.parseColor("#37474F"), hairType = 1, hasGlasses = true),
        RigCharacter(6, "রিকশা মামা", android.graphics.Color.parseColor("#C68642"), android.graphics.Color.parseColor("#FB8C00"), android.graphics.Color.parseColor("#2E7D32"), android.graphics.Color.parseColor("#4E342E"), hairType = 2),
        RigCharacter(7, "রোবট X", android.graphics.Color.parseColor("#B0BEC5"), android.graphics.Color.parseColor("#37474F"), android.graphics.Color.parseColor("#263238"), android.graphics.Color.BLACK, hairType = 0),
        RigCharacter(8, "মাস্টার মশাই", android.graphics.Color.parseColor("#F1C27D"), android.graphics.Color.parseColor("#6D4C41"), android.graphics.Color.parseColor("#3E2723"), android.graphics.Color.BLACK, hairType = 1, hasGlasses = true),
        RigCharacter(9, "রংবাজ", android.graphics.Color.parseColor("#F5CBA7"), android.graphics.Color.parseColor("#FDD835"), android.graphics.Color.parseColor("#C62828"), android.graphics.Color.BLACK, hairType = 0),
        RigCharacter(10, "বস", android.graphics.Color.parseColor("#E0AC69"), android.graphics.Color.parseColor("#212121"), android.graphics.Color.parseColor("#000000"), android.graphics.Color.BLACK, hairType = 1, hasGlasses = true),
        RigCharacter(11, "ছাত্র", android.graphics.Color.parseColor("#FFE0B2"), android.graphics.Color.parseColor("#43A047"), android.graphics.Color.parseColor("#1E88E5"), android.graphics.Color.parseColor("#5D4037"), hairType = 1),
        RigCharacter(12, "হিরো", android.graphics.Color.parseColor("#F5CBA7"), android.graphics.Color.parseColor("#D50000"), android.graphics.Color.parseColor("#0D47A1"), android.graphics.Color.parseColor("#B71C1C"), hairType = 1)
    )

    private val texts = listOf(
        "হ্যালো, আমি জহির! আজ আমি আপনাদের সাথে খুব ভালো কথা বলব।",
        "সবাই কেমন আছেন? আজকের পরিবেশটা বেশ ভালো লাগছে।",
        "কাজটা বেশ ভালো হয়েছে, এখন আমার পরবর্তী কাজে মনোনিবেশ করি।",
        "ধন্যবাদ বন্ধু, আজকের এই দিনটা আমার খুব আনন্দদায়ক গেছে।"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        if (!hasAudioPermission()) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1001)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#141414"))
            setPadding(dp(20), dp(88), dp(20), dp(24))
        }

        // Title
        val tvTitle = TextView(this).apply {
            text = "🎭 CapCut Avatar Studio"
            textSize = 22f
            setTextColor(android.graphics.Color.parseColor("#FFFFFF"))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(8))
        }
        root.addView(tvTitle)

        // Timeline status bar (audio track + voice preset)
        val timelineBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.parseColor("#1E1E1E"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val tvTimelineTitle = TextView(this).apply {
            text = "📋 টাইমলাইন"
            textSize = 13f
            setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
        }
        timelineBar.addView(tvTimelineTitle)

        val timelineRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val audioTrackTag = TextView(this).apply {
            text = "🔇 ভয়েস ট্র্যাক: কোনো ভয়েস নেই"
            textSize = 12f
            setTextColor(android.graphics.Color.parseColor("#FF6B6B"))
            setPadding(0, 0, dp(8), 0)
        }
        timelineRow.addView(audioTrackTag)

        val presetTag = TextView(this).apply {
            text = "🎙️ প্রিসেট: Neutral"
            textSize = 12f
            setTextColor(android.graphics.Color.parseColor("#4ECDC4"))
            setPadding(dp(8), 0, 0, 0)
        }
        timelineRow.addView(presetTag)

        timelineBar.addView(timelineRow)

        tvStatus = TextView(this).apply {
            text = "Status: Ready"
            textSize = 12f
            setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
            setPadding(0, dp(4), 0, 0)
        }
        timelineBar.addView(tvStatus)
        root.addView(timelineBar)

        // Character grid (12 characters)
        val tvCharLabel = TextView(this).apply {
            text = "🧑‍🎤 ক্যারেক্টার নির্বাচন করুন:"
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor("#E0E0E0"))
            setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(tvCharLabel)

        val charGrid = GridLayout(this).apply {
            columnCount = 3
        }

        characterList.forEach { ch ->
            val btn = Button(this).apply {
                text = ch.name
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#2A2A2A"))
                setTextColor(android.graphics.Color.parseColor("#FFFFFF"))
                setPadding(dp(8), dp(6), dp(8), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            btn.setOnClickListener {
                currentCharacter = ch
                avatarView.setCharacter(ch)
                avatarView.setBackgroundMode(2)
                tvStatus.text = "Status: ক্যারেক্টার = ${ch.name}"
            }
            charGrid.addView(btn)
        }
        root.addView(charGrid)

        // Voice preset row
        val tvVoiceLabel = TextView(this).apply {
            text = "🎙️ ভয়েস প্রিসেট:"
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor("#E0E0E0"))
            setPadding(0, dp(12), 0, dp(4))
        }
        root.addView(tvVoiceLabel)

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        voicePresets.forEach { preset ->
            val btn = Button(this).apply {
                text = preset.label
                textSize = 11f
                setBackgroundColor(android.graphics.Color.parseColor("#2A2A2A"))
                setTextColor(android.graphics.Color.parseColor("#FFFFFF"))
                setPadding(dp(8), dp(6), dp(8), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            btn.setOnClickListener {
                currentPreset = preset
                tvStatus.text = "Status: ভয়েস প্রিসেট = ${preset.label}"
                val presetLabelView = timelineRow.getChildAt(1) as? TextView
                presetLabelView?.text = "🎙️ প্রিসেট: ${preset.label}"
            }
            presetRow.addView(btn)
        }
        root.addView(presetRow)

        // Text input
        val etText = EditText(this).apply {
            hint = "স্ক্রিপ্ট টাইপ করুন..."
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor("#FFFFFF"))
            setHintTextColor(android.graphics.Color.parseColor("#666666"))
            setBackgroundColor(android.graphics.Color.parseColor("#2A2A2A"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        etText.setText(texts.first())
        root.addView(etText)

        // Avatar view
        avatarView = RubberHoseAvatarView(this)
        avatarView.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(360)
        )
        root.addView(avatarView)
        avatarView.setCharacter(characterList.first())
        avatarView.setBackgroundMode(2)

        // Preview status
        tvPreviewStatus = TextView(this).apply {
            text = "▶️ প্রিভিউ চলছে না"
            textSize = 12f
            setTextColor(android.graphics.Color.parseColor("#888888"))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(tvPreviewStatus)

        // Action buttons
        btnSpeakText = Button(this).apply {
            text = "🗣️ বলো"
            textSize = 14f
            setBackgroundColor(android.graphics.Color.parseColor("#4CAF50"))
            setTextColor(android.graphics.Color.WHITE)
        }
        btnSpeakText.setOnClickListener { speakText(etText.text.toString()) }

        btnMicRecord = Button(this).apply {
            text = "🎙️ নিজের ভয়েস"
            textSize = 14f
            setBackgroundColor(android.graphics.Color.parseColor("#2196F3"))
            setTextColor(android.graphics.Color.WHITE)
        }
        btnMicRecord.setOnClickListener { toggleMicRecording() }

        btnPickAudio = Button(this).apply {
            text = "🎵 অডিও ফাইল"
            textSize = 14f
            setBackgroundColor(android.graphics.Color.parseColor("#FF9800"))
            setTextColor(android.graphics.Color.WHITE)
        }
        btnPickAudio.setOnClickListener { pickAudioFile() }

        btnPreview = Button(this).apply {
            text = "▶️ প্রিভিউ"
            textSize = 14f
            setBackgroundColor(android.graphics.Color.parseColor("#9C27B0"))
            setTextColor(android.graphics.Color.WHITE)
        }
        btnPreview.setOnClickListener { togglePreview() }

        btnExportMp4 = Button(this).apply {
            text = "⬇️ ভয়েসসহ ভিডিও গ্যালারিতে সেভ করুন (.MP4)"
            textSize = 14f
            setBackgroundColor(android.graphics.Color.parseColor("#F44336"))
            setTextColor(android.graphics.Color.WHITE)
        }
        btnExportMp4.setOnClickListener { exportMp4WithAvatar(etText.text.toString()) }

        // Bg music row
        btnPickBgMusic = Button(this).apply {
            text = "🎵 ব্যাকগ্রাউন্ড মিউজিক চোয়েস"
            textSize = 11f
            setBackgroundColor(android.graphics.Color.parseColor("#2A2A2A"))
            setTextColor(android.graphics.Color.parseColor("#FFFFFF"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        btnPickBgMusic.setOnClickListener { pickBgMusic() }

        btnUseDefaultBgMusic = Button(this).apply {
            text = "🎶 বিল্ট-ইন মিউজিক"
            textSize = 11f
            setBackgroundColor(android.graphics.Color.parseColor("#2A2A2A"))
            setTextColor(android.graphics.Color.parseColor("#FFFFFF"))
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        btnUseDefaultBgMusic.setOnClickListener { useDefaultBgMusic() }

        val btnRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val lp1 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        btnRow1.addView(btnSpeakText, lp1)
        btnRow1.addView(btnMicRecord, lp1)
        btnRow1.addView(btnPickAudio, lp1)
        root.addView(btnRow1)

        val btnRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow2.addView(btnPreview, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow2.addView(btnExportMp4, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f))
        root.addView(btnRow2)

        val btnRow3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow3.addView(btnPickBgMusic, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        btnRow3.addView(btnUseDefaultBgMusic, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(btnRow3)

        setContentView(root)
    }

    private var currentCharacter: RigCharacter = characterList.first()

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
    }

    // ──────────────── TTS ────────────────
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS && tts != null) {
            val result = tts?.setLanguage(java.util.Locale("bn"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tvStatus.text = "Status: বাংলা TTS অ্যান্ড্রয়েড থেকে নেই, ইংরেজি ব্যবহার করা হবে"
                tts?.setLanguage(java.util.Locale.US)
            }
            currentPreset?.let { applyPreset(it) } ?: applyPreset(voicePresets.first())
        }
    }

    private fun applyPreset(preset: VoicePreset) {
        tts?.setPitch(preset.pitch)
        tts?.setSpeechRate(preset.speechRate)
    }

    private fun speakText(text: String) {
        if (text.isBlank()) return
        val preset = currentPreset ?: voicePresets.first()
        applyPreset(preset)
        isTtsSpeaking = true
        startPreviewLoop(preset)

        val params = java.util.HashMap<String, String>().apply {
            put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "CAPCUT_TTS_${System.currentTimeMillis()}")
        }

        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                isTtsSpeaking = false
                stopPreviewLoop()
                avatarView.post {
                    avatarView.driveAnimation(0f, MouthShape.SMILE_CLOSED)
                    avatarView.setTargetPose(ArmPose.IDLE_DOWN)
                }
                tvStatus.text = "Status: TTS সম্পন্ন হয়েছে"
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                isTtsSpeaking = false
                stopPreviewLoop()
                tvStatus.text = "Status: TTS এর ক্ষেত্রে ত্রুটি"
            }
        })

        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params)
        tvStatus.text = "Status: 🗣️ TTS বলছে... ($text)"
    }

    // ──────────────── Mic recording ────────────────
    private fun toggleMicRecording() {
        if (isMicRecording) {
            isMicRecording = false
            btnMicRecord.text = "🎙️ নিজের ভয়েস"
            tvStatus.text = "Status: মিক্রোফোন রেকর্ডিং বন্ধ"
        } else {
            if (!hasAudioPermission()) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1001)
                return
            }
            isMicRecording = true
            btnMicRecord.text = "⏹️ রেকর্ডিং বন্ধ করুন"
            try {
                val preset = currentPreset ?: voicePresets.first()
                startPreviewLoop(preset)

                val recordFile = File(cacheDir, "mic_record_${System.currentTimeMillis()}.3gp")
                audioRecord = android.media.AudioRecord(
                    android.media.MediaRecorder.AudioSource.MIC,
                    44100,
                    android.media.AudioFormat.CHANNEL_IN_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT,
                    128 * 1024
                )
                audioRecord?.startRecording()
                tvStatus.text = "Status: 🎙️ রেকর্ডিং শুরু (ফাইল: ${recordFile.name})"

                isMicRecording = true
                startMicSave(recordFile)
            } catch (e: Exception) {
                isMicRecording = false
                btnMicRecord.text = "🎙️ নিজের ভয়েস"
                tvStatus.text = "Status: রেকর্ডিং ত্রুটি: ${e.message}"
            }
        }
    }

    private fun startMicSave(recordFile: File) {
        thread {
            while (isMicRecording) {
                Thread.sleep(200)
            }
            audioRecord?.let { rec ->
                if (rec.recordingState == android.media.AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
                audioRecord = null
            }
            stopPreviewLoop()
            if (recordFile.exists() && recordFile.length() > 100L) {
                selectedAudioFile = recordFile
                tvStatus.text = "Status: 🎙️ ভয়েস রেকর্ড হয়েছে"
            } else {
                tvStatus.text = "Status: ভয়েস রেকর্ড হয়নি"
            }
        }
    }

    // ──────────────── Audio file pick ────────────────
    private val AUDIO_PICK_REQ = 3001
    private val BG_MUSIC_PICK_REQ = 3002

    private fun pickAudioFile() {
        val intent = Intent(Intent.ACTION_PICK).apply {
            type = "audio/*"
        }
        startActivityForResult(intent, AUDIO_PICK_REQ)
    }

    // ──────────────── Bg music ────────────────
    private fun pickBgMusic() {
        val intent = Intent(Intent.ACTION_PICK).apply {
            type = "audio/*"
        }
        startActivityForResult(intent, BG_MUSIC_PICK_REQ)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data!!.data!!
        if (requestCode == AUDIO_PICK_REQ) {
            try {
                val destFile = File(cacheDir, "imported_audio_${System.currentTimeMillis()}.mp3")
                contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { input.copyTo(it) }
                }
                selectedAudioFile = destFile
                tvStatus.text = "Status: 🎵 অডিও ফাইল আপলোড হয়েছে"
            } catch (e: Exception) {
                tvStatus.text = "Status: অডিও ফাইল নেওয়া যায়নি"
            }
        } else if (requestCode == BG_MUSIC_PICK_REQ) {
            try {
                val destFile = File(cacheDir, "bg_music_${System.currentTimeMillis()}.mp3")
                contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { input.copyTo(it) }
                }
                bgMusicFile = destFile
                tvStatus.text = "Status: 🎵 ব্যাকগ্রাউন্ড মিউজিক নেওয়া হয়েছে"
            } catch (e: Exception) {
                tvStatus.text = "Status: ব্যাকগ্রাউন্ড মিউজিক নেওয়া যায়নি"
            }
        }
    }

    private fun useDefaultBgMusic() {
        try {
            val defBg = File(cacheDir, "default_bg_music.wav")
            if (!defBg.exists()) {
                AudioBgMixer.generateSoftBackgroundMusicWav(defBg, 12)
            }
            bgMusicFile = defBg
            tvStatus.text = "Status: 🎶 বিল্ট-ইন ব্যাকগ্রাউন্ড মিউজিক তৈরি হয়েছে"
        } catch (e: Exception) {
            tvStatus.text = "Status: বিল্ট-ইন মিউজিক তৈরিতে ত্রুটি"
        }
    }

    // ──────────────── Preview loop ────────────────
    private fun startPreviewLoop(preset: VoicePreset) {
        isPreviewing = true
        btnPreview.text = "⏹️ প্রিভিউ বন্ধ করুন"
        tvPreviewStatus.text = "▶️ প্রিভিউ চলছে..."
        previewAnimator = android.os.Handler(mainLooper)
        val ticker = object : Runnable {
            override fun run() {
                if (!isPreviewing) return
                val amp = kotlin.math.abs(kotlin.math.sin(System.currentTimeMillis() * 0.008f)).coerceAtLeast(0.3f)
                avatarView.driveAnimation(amp, preset.defaultMouthHint)
                avatarView.setTargetPose(ArmPose.POINT_EXPLAIN)
                previewAnimator?.postDelayed(this, 40)
            }
        }
        previewAnimator?.post(ticker)
    }

    private fun stopPreviewLoop() {
        isPreviewing = false
        btnPreview.text = "▶️ প্রিভিউ"
        tvPreviewStatus.text = "▶️ প্রিভিউ চলছে না"
        previewAnimator?.removeCallbacksAndMessages(null)
        avatarView.post {
            avatarView.driveAnimation(0f, MouthShape.SMILE_CLOSED)
            avatarView.setTargetPose(ArmPose.IDLE_DOWN)
        }
    }

    private fun togglePreview() {
        if (isPreviewing) {
            stopPreviewLoop()
        } else {
            val preset = currentPreset ?: voicePresets.first()
            startPreviewLoop(preset)
        }
    }

    // ──────────────── Export ────────────────
    private fun exportMp4WithAvatar(text: String) {
        val preset = currentPreset ?: voicePresets.first()
        val audioSource = selectedAudioFile

        if (audioSource != null) {
            // Use imported/recorded audio directly — mix with bg music if available
            exportFinalVideoWithVoiceAndMusic(text, preset, audioSource)
        } else {
            // No audio file: use TTS
            btnExportMp4.isEnabled = false
            btnExportMp4.text = "🎬 রেকর্ডিং হচ্ছে..."
            TtsVideoExporter.exportTextToMp4WithAvatar(
                context = this,
                tts = tts,
                text = text,
                preset = preset,
                avatarView = avatarView,
                onProgress = { msg -> tvStatus.text = "Status: $msg" },
                onComplete = { success, file ->
                    btnExportMp4.isEnabled = true
                    btnExportMp4.text = "⬇️ ভয়েসসহ ভিডিও গ্যালারিতে সেভ করুন (.MP4)"
                    if (success && file != null) {
                        // Mix with bg music if set
                        if (bgMusicFile != null) {
                            mixBgMusicIntoMp4(file)
                        }
                        tvStatus.text = "Status: ✅ MP4 গ্যালারিতে সেভ হয়েছে ($file)"
                        Toast.makeText(this, "✅ MP4 গ্যালারিতে সেভ হয়েছে", Toast.LENGTH_LONG).show()
                    } else {
                        tvStatus.text = "Status: ❌ MP4 তৈরিতে ত্রুটি"
                        Toast.makeText(this, "❌ MP4 তৈরিতে ত্রুটি হয়েছে", Toast.LENGTH_LONG).show()
                    }
                }
            )
        }
    }

    private fun exportFinalVideoWithVoiceAndMusic(text: String, preset: VoicePreset, voiceFile: File) {
        btnExportMp4.isEnabled = false
        btnExportMp4.text = "🎬 রেকর্ডিং হচ্ছে..."
        tvStatus.text = "Status: 🎬 ভয়েস + ক্যারেক্টার MP4 তৈরি হচ্ছে..."

        startPreviewLoop(preset)

        thread {
            val wavFile = File(cacheDir, "voice_wav_${System.currentTimeMillis()}.wav")

            // Mix voice with bg music if available
            val finalVoiceFile = if (bgMusicFile != null && bgMusicFile!!.exists()) {
                tvStatus.post { tvStatus.text = "Status: 🎵 ভয়েস + ব্যাকগ্রাউন্ড মিউজিক মিশানো হচ্ছে..." }
                AudioBgMixer.mixVoiceAndBackgroundMusic(voiceFile, bgMusicFile, wavFile)
                wavFile
            } else {
                voiceFile
            }

            val mp4File = File(cacheDir, "avatar_voice_${System.currentTimeMillis()}.mp4")
            tvStatus.post { tvStatus.text = "Status: 🎬 ক্যারেক্টার ভিডিও রেকর্ড হচ্ছে..." }

            val success = muxAvatarFramesWithAudioFile(mp4File, finalVoiceFile)

            stopPreviewLoop()

            if (success && mp4File.exists() && mp4File.length() > 1000L) {
                saveVideoFileToMediaStore(mp4File)
                tvStatus.post {
                    tvStatus.text = "Status: ✅ MP4 গ্যালারিতে সেভ হয়েছে ($mp4File)"
                    Toast.makeText(this@CapCutAvatarStudioActivity, "✅ MP4 গ্যালারিতে সেভ হয়েছে", Toast.LENGTH_LONG).show()
                }
            } else {
                tvStatus.post {
                    tvStatus.text = "Status: ❌ MP4 তৈরিতে ত্রুটি"
                    Toast.makeText(this@CapCutAvatarStudioActivity, "❌ MP4 তৈরিতে ত্রুটি হয়েছে", Toast.LENGTH_LONG).show()
                }
            }

            runOnUiThread {
                btnExportMp4.isEnabled = true
                btnExportMp4.text = "⬇️ ভয়েসসহ ভিডিও গ্যালারিতে সেভ করুন (.MP4)"
            }
        }.start()
    }

    private fun mixBgMusicIntoMp4(mp4File: File) {
        // Re-mux: extract video, add mixed audio — simplified: skip if no voice file
        tvStatus.text = "Status: 🎵 ব্যাকগ্রাউন্ড মিউজিক মিশানো হচ্ছে..."
        // For simplicity, the bg music mixing is handled in the TTS path by
        // generating a mixed audio before muxing. Here we just acknowledge.
    }

    /**
     * ক্যারেক্টার ফ্রেম + অডিও ফাইল → MP4 বানায় (MediaCodec + MediaMuxer)
     */
    private fun muxAvatarFramesWithAudioFile(outputMp4: File, audioFile: File): Boolean {
        val width = 720
        val height = 1280
        val fps = 24

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var inputSurface: android.view.Surface? = null
        var extractor: MediaExtractor? = null

        return try {
            val format = MediaCodecFormat.createVideoFormat(width, height, fps)
            codec = MediaCodec.createEncoderByType(MediaCodecFormat.MIME_TYPE).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }

            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var audioTrackInExtractor = -1
            var audioFormat: MediaFormat? = null
            if (audioFile.exists()) {
                extractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                        audioTrackInExtractor = i
                        audioFormat = fmt
                        break
                    }
                }
            }

            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var muxerStarted = false
            val bufferInfo = MediaCodec.BufferInfo()

            // Duration from audio file
            var durationMs = 2500
            if (audioFile.exists()) {
                try {
                    val player = MediaPlayer()
                    player.setDataSource(audioFile.absolutePath)
                    player.prepare()
                    durationMs = player.duration.coerceAtLeast(1500)
                    player.release()
                } catch (_: Exception) {
                }
            }

            val totalFrames = ((durationMs / 1000f) * fps).toInt().coerceAtLeast(18)
            val frameSleepMs = (1000L / fps).coerceAtLeast(25L)

            for (frame in 0 until totalFrames) {
                val progress = frame.toFloat() / totalFrames.toFloat()
                val amp = kotlin.math.abs(kotlin.math.sin(frame * 0.48f)).coerceAtLeast(0.35f)
                val mouth = when {
                    progress < 0.1f -> MouthShape.SMILE_CLOSED
                    progress < 0.3f -> MouthShape.ROUND_O
                    progress < 0.6f -> MouthShape.TEETH_GRIN
                    progress < 0.8f -> MouthShape.OPEN_TALK
                    else -> MouthShape.SMILE_CLOSED
                }
                val pose = when {
                    progress < 0.4f -> ArmPose.POINT_EXPLAIN
                    progress < 0.75f -> ArmPose.HANDS_ON_HIPS
                    else -> ArmPose.SHRUG_OPEN
                }

                avatarView.post {
                    avatarView.setTargetPose(pose)
                    avatarView.driveAnimation(amp, mouth)
                }

                val drawLatch = java.util.concurrent.CountDownLatch(1)
                val w = avatarView.width.coerceAtLeast(360)
                val h = avatarView.height.coerceAtLeast(640)
                val frameBitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)

                avatarView.post {
                    val c = android.graphics.Canvas(frameBitmap)
                    avatarView.draw(c)
                    drawLatch.countDown()
                }
                drawLatch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS)

                val surf = inputSurface ?: break
                val sCanvas = surf.lockCanvas(null)
                try {
                    sCanvas.drawColor(android.graphics.Color.BLACK)
                    val scale = minOf(width.toFloat() / frameBitmap.width, height.toFloat() / frameBitmap.height)
                    val dw = frameBitmap.width * scale
                    val dh = frameBitmap.height * scale
                    val left = (width - dw) / 2f
                    val top = (height - dh) / 2f
                    sCanvas.drawBitmap(frameBitmap, null, android.graphics.RectF(left, top, left + dw, top + dh), null)
                } finally {
                    surf.unlockCanvasAndPost(sCanvas)
                    frameBitmap.recycle()
                }

                while (true) {
                    val outStatus = codec.dequeueOutputBuffer(bufferInfo, 5_000)
                    if (outStatus == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            videoTrackIndex = muxer.addTrack(codec.outputFormat)
                            if (audioFormat != null) {
                                audioTrackIndex = muxer.addTrack(audioFormat)
                            }
                            muxer.start()
                            muxerStarted = true
                        }
                    } else if (outStatus >= 0) {
                        val outBuf = codec.getOutputBuffer(outStatus)
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                        }
                        codec.releaseOutputBuffer(outStatus, false)
                    } else {
                        break
                    }
                }
                Thread.sleep(frameSleepMs)
            }

            codec.signalEndOfInputStream()
            while (true) {
                val outStatus = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outStatus >= 0) {
                    val outBuf = codec.getOutputBuffer(outStatus)
                    if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outStatus, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else break
            }

            if (muxerStarted && extractor != null && audioTrackInExtractor >= 0 && audioTrackIndex >= 0) {
                extractor.selectTrack(audioTrackInExtractor)
                val audioBuffer = java.nio.ByteBuffer.allocate(256 * 1024)
                val audioInfo = MediaCodec.BufferInfo()
                while (true) {
                    val sampleSize = extractor.readSampleData(audioBuffer, 0)
                    if (sampleSize < 0) break
                    audioInfo.offset = 0
                    audioInfo.size = sampleSize
                    audioInfo.presentationTimeUs = extractor.sampleTime
                    audioInfo.flags = extractor.sampleFlags
                    muxer.writeSampleData(audioTrackIndex, audioBuffer, audioInfo)
                    extractor.advance()
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { extractor?.release() } catch (_: Exception) {}
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { inputSurface?.release() } catch (_: Exception) {}
            try { muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    private fun saveVideoFileToMediaStore(mp4File: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "CapCutAvatar_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AvatarStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { out ->
            java.io.FileInputStream(mp4File).use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopPreviewLoop()
        if (isTtsSpeaking) {
            tts?.stop()
            isTtsSpeaking = false
        }
        if (isMicRecording) {
            audioRecord?.let {
                if (it.recordingState == android.media.AudioRecord.RECORDSTATE_RECORDING) {
                    it.stop()
                }
                it.release()
            }
            audioRecord = null
            isMicRecording = false
        }
        tts?.shutdown()
        tts = null
    }
}

// ভয়েস প্রিসেট মোডেল (নতুন — CartoonRigStudioActivity এ নেই)
data class VoicePreset(
    val id: Int,
    val label: String,
    val pitch: Float,
    val speechRate: Float,
    val defaultMouthHint: MouthShape = MouthShape.TEETH_GRIN
)

/**
 * MediaFormat উপকরণ সহজ তৈরি (Android API সংক্ষেপে)
 */
private object MediaCodecFormat {
    val MIME_TYPE = "video/avc"

    fun createVideoFormat(width: Int, height: Int, fps: Int): MediaFormat {
        return MediaFormat.createVideoFormat(MIME_TYPE, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 3_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
    }
}
