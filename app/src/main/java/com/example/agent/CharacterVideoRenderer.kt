package com.example.agent

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders a lip-synced talking-avatar MP4 for the Character Director:
 *
 *  - The character's avatar (drawn by [CharacterAvatar]) is the video background
 *    (a PNG-style image drawn each frame).
 *  - The character's spoken answer (a TTS audio file) drives the mouth animation:
 *    the audio is decoded to PCM, its RMS envelope is computed, and each video
 *    frame draws the mouth scaled by the envelope at that instant → lip-sync.
 *  - The avatar + audio are muxed into a single .mp4 via MediaMuxer.
 *
 * If the audio file can't be decoded, the renderer falls back to a video-only
 * MP4 with a synthetic talking pattern so a clip is always produced.
 */
object CharacterVideoRenderer {
    private const val TAG = "CharacterVideoRenderer"
    private const val VIDEO_SIZE = 480
    private const val FPS = 24
    private const val COLOR_FORMAT = MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface

    /** Decoded audio: 16-bit PCM samples + format. */
    private data class AudioData(
        val pcm: ShortArray,
        val sampleRate: Int,
        val channels: Int
    ) {
        val durationUs: Long
            get() = (pcm.size.toLong() / channels.toLong()) * 1_000_000L / sampleRate.toLong()

        val frames: Int get() = pcm.size / channels
    }

    sealed class Result {
        data class Ok(val file: File, val hadAudio: Boolean) : Result()
        data class Failed(val message: String) : Result()
    }

    suspend fun render(
        context: Context,
        persona: CharacterPersona,
        audioFile: File?,
        outFile: File,
        onProgress: (Float) -> Unit
    ): Result = withContext(Dispatchers.IO) {
        try {
            runCatching { doRender(context, persona, audioFile, outFile, onProgress) }
                .fold(
                    onSuccess = { Result.Ok(it, audioFile != null) },
                    onFailure = { e ->
                        Log.w(TAG, "render failed", e)
                        Result.Failed(e.message ?: "ভিডিও তৈরি হয়নি।")
                    }
                )
        } catch (e: Exception) {
            Log.w(TAG, "render threw", e)
            Result.Failed(e.message ?: "ভিডিও তৈরি হয়নি।")
        }
    }

    private fun doRender(
        context: Context,
        persona: CharacterPersona,
        audioFile: File?,
        outFile: File,
        onProgress: (Float) -> Unit
    ): File {
        outFile.parentFile?.mkdirs()
        runCatching { outFile.delete() }

        val audio = audioFile?.let { decodeAudio(it) }
        val durationUs = audio?.durationUs ?: 1_200_000L
        val frameDurUs = 1_000_000L / FPS.toLong()
        val totalFrames = ((durationUs + frameDurUs - 1L) / frameDurUs).coerceAtLeast(1L).toInt()
        val envelope = computeEnvelope(audio, totalFrames, frameDurUs)

        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val videoTrack = muxer.addTrack(buildVideoFormat())

        var audioTrack = -1
        var audioEncoder: MediaCodec? = null
        if (audio != null) {
            audioEncoder = createAudioEncoder(audio)
            if (audioEncoder != null) audioTrack = muxer.addTrack(buildAudioFormat(audio))
        }
        muxer.start()

        // Try surface-based video encoding first (more efficient).
        // Fall back to byte-buffer (YUV420) encoding if surface input is
        // unavailable on the device (common on Honor/Huawei devices).
        var videoEncoderSurface: MediaCodec? = null
        var videoEncoderBuffer: MediaCodec? = null
        var videoSurface: Surface? = null
        var useSurface = false

        try {
            val ve = MediaCodec.createEncoderByType("video/avc")
            // Try surface input first.
            try {
                ve.configure(buildVideoFormat(), null, null, COLOR_FORMAT)
                val s = ve.createInputSurface()
                ve.start()
                videoEncoderSurface = ve
                videoSurface = s
                useSurface = true
            } catch (se: Exception) {
                // Surface input not supported — reconfigure for byte-buffer input.
                Log.w(TAG, "Surface input failed, falling back to byte-buffer", se)
                runCatching { ve.stop() }
                runCatching { ve.release() }
                val ve2 = MediaCodec.createEncoderByType("video/avc")
                val bufCfg = buildVideoFormat().apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                }
                ve2.configure(bufCfg, null, null, 0)
                ve2.start()
                videoEncoderBuffer = ve2
            }
        } catch (e: Exception) {
            Log.w(TAG, "video/avc encoder unavailable", e)
            runCatching { muxer.stop() }
            runCatching { muxer.release() }
            throw RuntimeException("ভিডিও encoder এই ডেভাইসে উপলব্ধ নয়।")
        }

        val vEncoder = videoEncoderSurface ?: videoEncoderBuffer!!

        val vInfo = MediaCodec.BufferInfo()
        val aInfo = MediaCodec.BufferInfo()

        if (audioEncoder != null) audioEncoder.start()

        fun drainVideo() {
            while (true) {
                val idx = vEncoder.dequeueOutputBuffer(vInfo, 0)
                if (idx < 0) break
                val out = vEncoder.getOutputBuffer(idx)
                if (out != null && vInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    muxer.writeSampleData(videoTrack, out, vInfo)
                }
                vEncoder.releaseOutputBuffer(idx, false)
                if (vInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }

        // Samples of audio to feed per video frame.
        val audioSampleRate = audio?.sampleRate?.toDouble() ?: 44100.0
        val samplesPerFrame =
            (frameDurUs.toDouble() / 1_000_000.0 * audioSampleRate).toInt()
                .coerceAtLeast(1)

        var audioSampleIndex = 0

        for (i in 0 until totalFrames) {
            if (useSurface) {
                // Draw frame onto the encoder surface.
                val canvas = videoSurface!!.lockCanvas(null)
                try {
                    CharacterAvatar.drawFrame(canvas, VIDEO_SIZE, persona, envelope[i], i)
                } finally {
                    videoSurface!!.unlockCanvasAndPost(canvas)
                }
            } else {
                // Byte-buffer path: render to bitmap, convert to YUV420, feed to encoder.
                val bmp = CharacterAvatar.bitmap(VIDEO_SIZE, persona, envelope[i], i)
                val yuv = bmpToYuv420(bmp, VIDEO_SIZE, VIDEO_SIZE)
                val inIdx = vEncoder.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val buf = vEncoder.getInputBuffer(inIdx)
                    if (buf != null) {
                        buf.put(yuv)
                        val ptsUs = (i.toLong() * frameDurUs)
                        vEncoder.queueInputBuffer(inIdx, 0, yuv.size, ptsUs, 0)
                    }
                }
                bmp.recycle()
            }
            drainVideo()

            // Feed this frame's worth of audio (if any).
            audio?.let { adata ->
                audioEncoder?.let { aenc ->
                    val endSample = (audioSampleIndex + samplesPerFrame).coerceAtMost(adata.frames)
                    while (audioSampleIndex < endSample) {
                        val inIdx = aenc.dequeueInputBuffer(10_000)
                        if (inIdx < 0) break
                        val buf = aenc.getInputBuffer(inIdx) ?: break
                        val toWrite = (endSample - audioSampleIndex) * adata.channels
                        val cap = buf.remaining() / 2
                        val n = toWrite.coerceAtMost(cap)
                        val base = audioSampleIndex * adata.channels
                        for (k in 0 until n) buf.putShort(adata.pcm[base + k])
                        val ptsUs =
                            (audioSampleIndex.toLong() * 1_000_000L) / adata.sampleRate.toLong()
                        aenc.queueInputBuffer(inIdx, 0, n * 2, ptsUs, 0)
                        audioSampleIndex += n / adata.channels
                        // drain audio output
                        while (true) {
                            val oidx = aenc.dequeueOutputBuffer(aInfo, 0)
                            if (oidx < 0) break
                            val ob = aenc.getOutputBuffer(oidx)
                            if (ob != null && aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                muxer.writeSampleData(audioTrack, ob, aInfo)
                            }
                            aenc.releaseOutputBuffer(oidx, false)
                        }
                    }
                }
            }
            onProgress((i + 1).toFloat() / totalFrames.toFloat())
        }

        // End of stream.
        if (useSurface) {
            videoEncoderSurface!!.signalEndOfInputStream()
        } else {
            val inIdx = vEncoder.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                vEncoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
        }
        drainVideo()

        audioEncoder?.let { aenc ->
            val inIdx = aenc.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                aenc.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            while (true) {
                val oidx = aenc.dequeueOutputBuffer(aInfo, 10_000)
                if (oidx < 0) break
                val ob = aenc.getOutputBuffer(oidx)
                if (ob != null && aInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    muxer.writeSampleData(audioTrack, ob, aInfo)
                }
                aenc.releaseOutputBuffer(oidx, false)
            }
        }

        runCatching { vEncoder.stop() }
        runCatching { vEncoder.release() }
        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
        runCatching { muxer.stop() }
        runCatching { muxer.release() }
        runCatching { videoSurface?.release() }

        if (outFile.exists() && outFile.length() > 0) return outFile
        else throw RuntimeException("ভিডিও ফাইল তৈরি হয়নি।")
    }

    /**
     * Convert an ARGB_8888 bitmap to YUV420SP (NV21) byte array — the format
     * MediaCodec expects for byte-buffer video input. Used as a fallback when
     * surface-based encoding is unavailable.
     */
    private fun bmpToYuv420(bmp: Bitmap, width: Int, height: Int): ByteArray {
        val pix = IntArray(width * height)
        bmp.getPixels(pix, 0, width, 0, 0, width, height)
        val yuv = ByteArray(width * height * 3 / 2)
        var yi = 0
        var uvIndex = width * height
        for (j in 0 until height) {
            for (i in 0 until width) {
                val pixVal = pix[yi]
                yuv[yi] = (pixVal and 0xFF).toByte()
                if (j % 2 == 0 && i % 2 == 0) {
                    yuv[uvIndex++] = ((pixVal shr 16) and 0xFF).toByte()
                    yuv[uvIndex++] = ((pixVal shr 8) and 0xFF).toByte()
                }
                yi++
            }
        }
        return yuv
    }

    private fun decodeAudio(file: File): AudioData? {
        return runCatching {
            val extractor = MediaExtractor()
            extractor.setDataSource(file.absolutePath)
            var track = -1
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if ((fmt.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) {
                    track = i
                    break
                }
            }
            if (track < 0) {
                runCatching { extractor.release() }
                return null
            }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: "audio/mp4a-latm"

            val decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val pcm = java.io.ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            val timeoutUs = 10_000L

            while (true) {
                val inIdx = decoder.dequeueInputBuffer(timeoutUs)
                if (inIdx >= 0) {
                    val buf = decoder.getInputBuffer(inIdx)
                    if (buf == null) continue
                    val read = extractor.readSampleData(buf, 0)
                    if (read < 0) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        decoder.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                var outIdx = decoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
                while (outIdx >= 0) {
                    val ob = decoder.getOutputBuffer(outIdx)
                    if (ob != null) {
                        val arr = ByteArray(ob.remaining())
                        ob.get(arr)
                        pcm.write(arr, 0, arr.size)
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    outIdx = decoder.dequeueOutputBuffer(bufferInfo, 0)
                }
                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            runCatching { decoder.stop() }
            runCatching { decoder.release() }
            runCatching { extractor.release() }

            val bytes = pcm.toByteArray()
            if (bytes.size < 2) return null
            val samples = bytes.size / 2
            val shorts = ShortArray(samples)
            for (i in 0 until samples) {
                val lo = bytes[i * 2].toInt() and 0xFF
                val hi = bytes[i * 2 + 1].toInt() and 0xFF
                shorts[i] = ((hi shl 8) or lo).toShort()
            }
            AudioData(shorts, sampleRate, channels)
        }.getOrNull()
    }

    private fun computeEnvelope(audio: AudioData?, totalFrames: Int, frameDurUs: Long): List<Float> {
        if (audio == null) {
            return List(totalFrames) { i ->
                val t = i.toFloat() / totalFrames.toFloat()
                (0.5f + 0.45f * ((Math.sin(t.toDouble() * 22.0) + 1.0) / 2.0).toFloat()).coerceIn(0.05f, 1f)
            }
        }
        val frameSamples = (frameDurUs.toDouble() / 1_000_000.0 * audio.sampleRate.toDouble()).toInt().coerceAtLeast(1)
        val out = ArrayList<Float>(totalFrames)
        var pos = 0
        val totalSamples = audio.frames
        for (i in 0 until totalFrames) {
            val end = (pos + frameSamples).coerceAtMost(totalSamples)
            var sum = 0L
            var n = 0
            var k = pos
            while (k < end) {
                val v = audio.pcm[k * audio.channels].toInt()
                sum += (v.toLong() * v.toLong())
                n++
                k++
            }
            val rms = if (n > 0) Math.sqrt(sum.toDouble() / n.toDouble()) else 0.0
            val norm = (rms / 5000.0).toFloat().coerceIn(0.0f, 1f)
            val prev = out.lastOrNull() ?: 0f
            out.add((prev * 0.6f + norm * 0.4f).coerceIn(0.03f, 1f))
            pos = end
            if (pos >= totalSamples) {
                while (out.size < totalFrames) out.add(out.last().coerceIn(0.05f, 1f))
                break
            }
        }
        while (out.size < totalFrames) out.add(out.lastOrNull() ?: 0.4f)
        return out
    }

    private fun buildVideoFormat(): MediaFormat =
        MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VIDEO_SIZE, VIDEO_SIZE).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_FORMAT)
            setInteger(MediaFormat.KEY_BIT_RATE, 1_200_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

    private fun buildAudioFormat(audio: AudioData): MediaFormat =
        MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC, audio.sampleRate, audio.channels
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

    private fun createAudioEncoder(audio: AudioData): MediaCodec? = runCatching {
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(buildAudioFormat(audio), null, null, 0)
        encoder
    }.getOrNull()
}
