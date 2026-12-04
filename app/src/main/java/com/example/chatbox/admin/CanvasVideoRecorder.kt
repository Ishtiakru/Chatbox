package com.example.chatbox.admin

import android.content.ContentValues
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
    private var recordError: String? = null

    /** রেকর্ডিং সফলভাবে শেষ হলে true, ভুল হলে false */
    var isRecordingSuccessful: Boolean = false
        private set

    fun startRecording(outFile: File) {
        if (isRunning) return
        outputFile = outFile
        isRunning = true
        recordError = null
        isRecordingSuccessful = false

        // ১. টার্গেট ভিউ লেআউট নিশ্চিত করুন — width/height ০ হলে রেকর্ডিং ফেইল হবে
        targetView.post {
            try {
                targetView.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED),
                    android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED)
                )
                targetView.layout(0, 0, targetView.measuredWidth, targetView.measuredHeight)
            } catch (_: Exception) {}
        }

        // ২. MediaFormat + MediaCodec encoder + MediaMuxer সेट আপ
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }
        } catch (e: Exception) {
            recordError = "MediaCodec configure failed: ${e.message}"
            isRunning = false
            return
        }

        try {
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Exception) {
            recordError = "MediaMuxer init failed: ${e.message}"
            isRunning = false
            release()
            return
        }

        trackIndex = -1
        muxerStarted = false

        // ৩. রেকর্ডিং থ্রেড — প্রতিটি ফ্রেম Surface canvas এ রেন্ডার করে encoder তে দিয়ে MP4 বানায়
        recordThread = Thread {
            val bufferInfo = MediaCodec.BufferInfo()
            val frameDurationUs = 1_000_000L / fps

            try {
                while (isRunning) {
                    val surface = inputSurface ?: break
                    val canvas: Canvas? = try {
                        surface.lockCanvas(null)
                    } catch (e: Exception) {
                        // lockCanvas ফেইল হলে ফ্রেম Skip করে পরবর্তী চেষ্টা করুন
                        Thread.sleep(16)
                        continue
                    }
                    if (canvas == null) {
                        // lockCanvas null দিলে ফ্রেম Skip করে পরবর্তী চেষ্টা করুন
                        Thread.sleep(16)
                        continue
                    }

                    try {
                        canvas.drawColor(android.graphics.Color.BLACK)
                        val vw = targetView.width.coerceAtLeast(1)
                        val vh = targetView.height.coerceAtLeast(1)
                        val scaleX = width.toFloat() / vw
                        val scaleY = height.toFloat() / vh
                        canvas.save()
                        canvas.scale(scaleX, scaleY)
                        targetView.draw(canvas)
                        canvas.restore()
                    } catch (e: Exception) {
                        // ফ্রেম রেন্ডার ফেইল — এর ফলে রেকর্ডিং বন্ধ হবে না, পরবর্তী ফ্রেম চেষ্টা করুন
                    } finally {
                        try {
                            surface.unlockCanvasAndPost(canvas)
                        } catch (_: Exception) {}
                    }

                    drainEncoder(bufferInfo, endOfStream = false)
                    try {
                        Thread.sleep(frameDurationUs / 1000L)
                    } catch (_: InterruptedException) {
                        break
                    }
                }

                // ৪. EOS সিগনাল + শেষ ফ্রেম drain
                try { codec?.signalEndOfInputStream() } catch (_: Exception) {}
                drainEncoder(bufferInfo, endOfStream = true)

                // ৫. muxer ঠিকমতো stop + release করে ফাইল finalize করুন
                if (muxerStarted) {
                    try { muxer?.stop() } catch (_: Exception) {}
                }
                try { muxer?.release() } catch (_: Exception) {}
                muxer = null
                muxerStarted = false

                // ফাইল ভালো আছে কিনা চেক করুন
                val f = outputFile
                if (f != null && f.exists() && f.length() > 1024L) {
                    isRecordingSuccessful = true
                } else {
                    recordError = "Output file too small: ${f?.length() ?: 0} bytes"
                }
            } catch (e: Exception) {
                recordError = "Record thread exception: ${e.message}"
            } finally {
                release()
            }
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
            recordThread?.join(3000)
        } catch (_: InterruptedException) {}
        return outputFile
    }

    /** রেকর্ডিং সম্পূর্ণ সফল হলে true — ফাইল ১KB এর বেশি হলে ধরে নেওয়া হয় */
    fun hasValidOutput(): Boolean = isRecordingSuccessful

    /** রেকর্ডিং সময় কোন ত্রুটি হয়েছে কিনা */
    fun errorMessage(): String? = recordError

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
        val success = resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(videoFile).use { input -> input.copyTo(out) }
            true
        } ?: false

        if (!success) {
            Toast.makeText(context, "ভিডিও গ্যালারিতে সেভ করতে পারা যায়নি!", Toast.LENGTH_SHORT).show()
            // সেভ ফেইল হলে pending নেওয়া কাজে আসে না, ফেরত দিয়ে দিন
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        Toast.makeText(context, "ভিডিও গ্যালারিতে (Movies/AvatarStudio) সেভ হয়েছে!", Toast.LENGTH_LONG).show()
    } else {
        Toast.makeText(context, "গ্যালারিতে ভিডিও সেভ করতে পারা যায়নি!", Toast.LENGTH_SHORT).show()
    }
}
