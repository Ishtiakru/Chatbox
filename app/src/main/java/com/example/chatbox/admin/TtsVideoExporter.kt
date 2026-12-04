package com.example.chatbox.admin

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Surface
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sin

object TtsVideoExporter {

    /**
     * ১. টেক্সট ও ভয়েস প্রিসেট অনুযায়ী অডিও ফাইল তৈরি করে
     * ২. ক্যারেক্টার অ্যানিমেশন ফ্রেম এনকোড করে
     * ৩. অডিও + ভিডিও একসাথে .MP4 বানিয়ে গ্যালারিতে সেভ করে
     */
    fun exportTextToMp4WithAvatar(
        context: Context,
        tts: TextToSpeech?,
        text: String,
        preset: VoicePreset,
        avatarView: RubberHoseAvatarView,
        onProgress: (String) -> Unit,
        onComplete: (Boolean, File?) -> Unit
    ) {
        if (tts == null) {
            onComplete(false, null)
            return
        }
        val localTts: TextToSpeech = tts

        Thread {
            val wavFile = File(context.cacheDir, "tts_speech_${System.currentTimeMillis()}.wav")
            val mp4File = File(context.cacheDir, "tts_avatar_${System.currentTimeMillis()}.mp4")

            onProgress("🎙️ ${preset.label} ভয়েসে অডিও রেন্ডার হচ্ছে...")

            val latch = CountDownLatch(1)
            var synthSuccess = false

            localTts.setPitch(preset.pitch)
            localTts.setSpeechRate(preset.speechRate)

            localTts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    synthSuccess = wavFile.exists() && wavFile.length() > 100L
                    latch.countDown()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    synthSuccess = false
                    latch.countDown()
                }
            })

            val params = java.util.HashMap<String, String>().apply {
                put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "TTS_EXPORT_ID")
            }
            val queueStatus = localTts.synthesizeToFile(text, params, wavFile, "TTS_EXPORT_ID")
            if (queueStatus != TextToSpeech.SUCCESS) {
                onComplete(false, null)
                return@Thread
            }

            latch.await(20, TimeUnit.SECONDS)

            // অডিও ফাইল থেকে দৈর্ঘ্য নির্ণয় (fallback হিসেবে টেক্সটের দৈর্ঘ্য অনুযায়ী হিসাব)
            val durationMs = if (synthSuccess) {
                getAudioDurationMs(wavFile).coerceAtLeast(1200)
            } else {
                (text.length * 85).coerceIn(1800, 15000)
            }

            onProgress("🎬 ক্যারেক্টার লিপ-সিং ও MP4 ভিডিও তৈরি হচ্ছে...")

            val muxed = renderVideoAndMuxAudio(
                avatarView = avatarView,
                audioFile = if (synthSuccess) wavFile else null,
                outputMp4 = mp4File,
                durationMs = durationMs,
                preset = preset,
                scriptText = text
            )

            if (muxed && mp4File.exists() && mp4File.length() > 1000L) {
                saveMp4ToGallery(context, mp4File)
                onComplete(true, mp4File)
            } else {
                onComplete(false, null)
            }
        }.start()
    }

    private fun getAudioDurationMs(file: File): Int {
        val player = MediaPlayer()
        return try {
            player.setDataSource(file.absolutePath)
            player.prepare()
            player.duration
        } catch (_: Exception) {
            2500
        } finally {
            player.release()
        }
    }

    private fun renderVideoAndMuxAudio(
        avatarView: RubberHoseAvatarView,
        audioFile: File?,
        outputMp4: File,
        durationMs: Int,
        preset: VoicePreset,
        scriptText: String,
        width: Int = 720,
        height: Int = 1280,
        fps: Int = 24
    ): Boolean {
        var videoCodec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var inputSurface: Surface? = null
        var extractor: MediaExtractor? = null

        return try {
            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 3_500_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }

            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            var audioTrackInExtractor = -1
            var audioFormat: MediaFormat? = null
            if (audioFile != null && audioFile.exists()) {
                try {
                    extractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }
                    for (i in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                        if (mime.startsWith("audio/")) {
                            audioTrackInExtractor = i
                            audioFormat = fmt
                            break
                        }
                    }
                } catch (_: Exception) {
                    audioFormat = null
                }
            }

            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var muxerStarted = false

            val bufferInfo = MediaCodec.BufferInfo()
            val totalFrames = ((durationMs / 1000f) * fps).toInt().coerceAtLeast(18)
            val frameSleepMs = (1000L / fps).coerceAtLeast(25L)

            for (frame in 0 until totalFrames) {
                val progress = frame.toFloat() / totalFrames.toFloat()
                val charIndex = (progress * scriptText.length).toInt().coerceIn(0, (scriptText.length - 1).coerceAtLeast(0))
                val currentChar = scriptText.getOrElse(charIndex) { 'a' }

                val mouthShape = when (currentChar.lowercaseChar()) {
                    ' ', '.', ',', '?' -> MouthShape.SMILE_CLOSED
                    'o', 'u', 'ও', 'উ', 'ো', 'ু' -> MouthShape.ROUND_O
                    'm', 'b', 'p', 'ম', 'ব', 'প', 'ভ', 'ফ' -> MouthShape.PRESSED_M
                    'e', 'i', 'এ', 'ই', 'ে', 'ি', 'স', 'শ' -> MouthShape.TEETH_GRIN
                    else -> preset.defaultMouthHint
                }

                val pose = when {
                    scriptText.contains("?") || scriptText.contains("কি") -> ArmPose.SHRUG_OPEN
                    progress < 0.4f -> ArmPose.POINT_EXPLAIN
                    progress < 0.75f -> ArmPose.HANDS_ON_HIPS
                    else -> ArmPose.SHRUG_OPEN
                }

                val amp = if (currentChar == ' ') 0.12f else abs(sin(frame * 0.48f)).coerceAtLeast(0.35f)

                val drawLatch = CountDownLatch(1)
                val w = avatarView.width.coerceAtLeast(360)
                val h = avatarView.height.coerceAtLeast(640)
                val frameBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

                avatarView.post {
                    avatarView.setTargetPose(pose)
                    avatarView.driveAnimation(amp, mouthShape)
                    val c = Canvas(frameBitmap)
                    avatarView.draw(c)
                    drawLatch.countDown()
                }
                drawLatch.await(300, TimeUnit.MILLISECONDS)

                val surf = inputSurface ?: break
                val sCanvas = surf.lockCanvas(null)
                try {
                    sCanvas.drawColor(Color.BLACK)
                    val scale = minOf(width.toFloat() / frameBitmap.width, height.toFloat() / frameBitmap.height)
                    val dw = frameBitmap.width * scale
                    val dh = frameBitmap.height * scale
                    val left = (width - dw) / 2f
                    val top = (height - dh) / 2f
                    sCanvas.drawBitmap(frameBitmap, null, RectF(left, top, left + dw, top + dh), null)
                } finally {
                    surf.unlockCanvasAndPost(sCanvas)
                    frameBitmap.recycle()
                }

                while (true) {
                    val outStatus = videoCodec.dequeueOutputBuffer(bufferInfo, 5_000)
                    if (outStatus == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerStarted) {
                            videoTrackIndex = muxer.addTrack(videoCodec.outputFormat)
                            if (audioFormat != null) {
                                audioTrackIndex = muxer.addTrack(audioFormat)
                            }
                            muxer.start()
                            muxerStarted = true
                        }
                    } else if (outStatus >= 0) {
                        val outBuf = videoCodec.getOutputBuffer(outStatus)
                        if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                        }
                        videoCodec.releaseOutputBuffer(outStatus, false)
                    } else {
                        break
                    }
                }
                Thread.sleep(frameSleepMs)
            }

            videoCodec.signalEndOfInputStream()
            while (true) {
                val outStatus = videoCodec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outStatus >= 0) {
                    val outBuf = videoCodec.getOutputBuffer(outStatus)
                    if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                    }
                    videoCodec.releaseOutputBuffer(outStatus, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                } else {
                    break
                }
            }

            if (muxerStarted && extractor != null && audioTrackInExtractor >= 0 && audioTrackIndex >= 0) {
                extractor.selectTrack(audioTrackInExtractor)
                val audioBuffer = ByteBuffer.allocate(256 * 1024)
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

            avatarView.post {
                avatarView.driveAnimation(0f, MouthShape.SMILE_CLOSED)
                avatarView.setTargetPose(ArmPose.IDLE_DOWN)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            try { extractor?.release() } catch (_: Exception) {}
            try { videoCodec?.stop() } catch (_: Exception) {}
            try { videoCodec?.release() } catch (_: Exception) {}
            try { inputSurface?.release() } catch (_: Exception) {}
            try { muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    private fun saveMp4ToGallery(context: Context, mp4File: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "TTS_Avatar_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AvatarStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(mp4File).use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
    }
}
