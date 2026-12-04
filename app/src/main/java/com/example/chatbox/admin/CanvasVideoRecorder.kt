package com.example.chatbox.admin

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import android.view.View
import android.widget.Toast
import java.io.File
import java.io.FileInputStream

class CanvasVideoRecorder(
    private val targetView: View,
    private val width: Int = 720,
    private val height: Int = 1280,
    private val fps: Int = 30
) {
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var inputSurface: Surface? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var isRunning = false
    private var outputFile: File? = null
    private var recordThread: Thread? = null

    fun startRecording(outFile: File) {
        if (isRunning) return
        outputFile = outFile
        isRunning = true

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = createInputSurface()
            start()
        }

        muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        trackIndex = -1
        muxerStarted = false

        recordThread = Thread {
            val bufferInfo = MediaCodec.BufferInfo()
            val frameDurationUs = 1_000_000L / fps
            var frameIndex = 0L

            while (isRunning) {
                val surface = inputSurface ?: break
                val canvas: Canvas = surface.lockCanvas(null)
                try {
                    canvas.drawColor(android.graphics.Color.BLACK)
                    val scaleX = width.toFloat() / targetView.width.coerceAtLeast(1)
                    val scaleY = height.toFloat() / targetView.height.coerceAtLeast(1)
                    canvas.save()
                    canvas.scale(scaleX, scaleY)
                    targetView.draw(canvas)
                    canvas.restore()
                } finally {
                    surface.unlockCanvasAndPost(canvas)
                }

                drainEncoder(bufferInfo, endOfStream = false)
                frameIndex++
                try {
                    Thread.sleep(frameDurationUs / 1000L)
                } catch (_: InterruptedException) {
                    break
                }
            }

            try {
                codec?.signalEndOfInputStream()
            } catch (_: Exception) {}
            drainEncoder(bufferInfo, endOfStream = true)
            release()
        }.apply { start() }
    }

    private fun drainEncoder(bufferInfo: MediaCodec.BufferInfo, endOfStream: Boolean) {
        val enc = codec ?: return
        val mx = muxer ?: return

        if (endOfStream) {
            try { enc.signalEndOfInputStream() } catch (_: Exception) {}
        }

        while (true) {
            val status = enc.dequeueOutputBuffer(bufferInfo, 10_000)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) continue
                    trackIndex = mx.addTrack(enc.outputFormat)
                    mx.start()
                    muxerStarted = true
                }
                status >= 0 -> {
                    val encodedData = enc.getOutputBuffer(status)
                    if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        mx.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }
                    enc.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    fun stopRecording(): File? {
        isRunning = false
        try {
            recordThread?.join(2000)
        } catch (_: InterruptedException) {}
        return outputFile
    }

    private fun release() {
        try { codec?.stop() } catch (_: Exception) {}
        try { codec?.release() } catch (_: Exception) {}
        codec = null

        try { inputSurface?.release() } catch (_: Exception) {}
        inputSurface = null

        try {
            if (muxerStarted) muxer?.stop()
        } catch (_: Exception) {}
        try { muxer?.release() } catch (_: Exception) {}
        muxer = null
        muxerStarted = false
    }
}

// তৈরি হওয়া MP4 ফাইল সরাসরি ফোনের Gallery / Movies ফোল্ডারে সেভ করার ফাংশন
fun saveMp4ToGallery(context: android.content.Context, videoFile: File?) {
    if (videoFile == null || !videoFile.exists() || videoFile.length() == 0L) {
        Toast.makeText(context, "ভিডিও ফাইল তৈরি হয়নি, আগে রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
        return
    }

    val values = ContentValues().apply {
        put(MediaStore.Video.Media.DISPLAY_NAME, "Avatar_Video_${System.currentTimeMillis()}.mp4")
        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AvatarStudio")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
    }

    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
    if (uri != null) {
        resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(videoFile).use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        Toast.makeText(context, "ভিডিও গ্যালারিতে (Movies/AvatarStudio) সেভ হয়েছে!", Toast.LENGTH_LONG).show()
    }
}
