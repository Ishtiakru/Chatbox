package com.example.chatbox.admin

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
    private val avatarView: View,
    private val width: Int = 720,
    private val height: Int = 1280,
    private val fps: Int = 25
) {
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var inputSurface: Surface? = null
    private var trackIndex = -1
    private var muxerStarted = false
    @Volatile private var isRecording = false
    private var outputFile: File? = null
    private var recordThread: Thread? = null

    fun start(outFile: File) {
        if (isRecording) return
        outputFile = outFile
        isRecording = true

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 3_500_000)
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
            val frameSleepMs = (1000L / fps).coerceAtLeast(20L)

            while (isRecording) {
                val frameBitmap = captureViewSafely(avatarView)
                if (frameBitmap != null) {
                    val surface = inputSurface ?: break
                    try {
                        val canvas: Canvas = surface.lockCanvas(null)
                        try {
                            canvas.drawColor(Color.BLACK)
                            val scale = minOf(
                                width.toFloat() / frameBitmap.width.coerceAtLeast(1),
                                height.toFloat() / frameBitmap.height.coerceAtLeast(1)
                            )
                            val drawW = frameBitmap.width * scale
                            val drawH = frameBitmap.height * scale
                            val left = (width - drawW) / 2f
                            val top = (height - drawH) / 2f

                            canvas.drawBitmap(
                                frameBitmap,
                                null,
                                android.graphics.RectF(left, top, left + drawW, top + drawH),
                                null
                            )
                        } finally {
                            surface.unlockCanvasAndPost(canvas)
                        }
                    } catch (_: Exception) {
                        // Surface release race condition ignore
                    } finally {
                        frameBitmap.recycle()
                    }
                }

                drainEncoder(bufferInfo, endOfStream = false)
                try {
                    Thread.sleep(frameSleepMs)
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

    private fun captureViewSafely(view: View): Bitmap? {
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        view.draw(c)
        return bmp
    }

    private fun drainEncoder(bufferInfo: MediaCodec.BufferInfo, endOfStream: Boolean) {
        val enc = codec ?: return
        val mx = muxer ?: return

        while (true) {
            val status = enc.dequeueOutputBuffer(bufferInfo, 10_000)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = mx.addTrack(enc.outputFormat)
                        mx.start()
                        muxerStarted = true
                    }
                }
                status >= 0 -> {
                    val outBuf = enc.getOutputBuffer(status)
                    if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        mx.writeSampleData(trackIndex, outBuf, bufferInfo)
                    }
                    enc.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        return
                    }
                }
            }
        }
    }

    fun stopAndGetFile(): File? {
        isRecording = false
        try {
            recordThread?.join(3000)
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

    fun saveVideoToGallery(context: Context): Boolean {
        val file = outputFile
        if (file == null || !file.exists() || file.length() < 500L) {
            Toast.makeText(context, "আগে 'বলো' বা 'ভয়েস' দিয়ে ভিডিও রেকর্ড করুন!", Toast.LENGTH_SHORT).show()
            return false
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
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false

        return try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            Toast.makeText(context, "🎬 ভিডিও গ্যালারিতে (Movies/AvatarStudio) সেভ হয়েছে!", Toast.LENGTH_LONG).show()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "ভিডিও সেভ করতে সমস্যা হয়েছে: ${e.message}", Toast.LENGTH_LONG).show()
            false
        }
    }
}
