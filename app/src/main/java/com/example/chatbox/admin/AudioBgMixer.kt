package com.example.chatbox.admin

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

object AudioBgMixer {

    /**
     * কোনো অডিও ফাইল না থাকলে বিল্ট-ইন হালকা ব্যাকগ্রাউন্ড মিউজিক (.wav) তৈরি করে
     */
    fun generateSoftBackgroundMusicWav(outFile: File, durationSec: Int = 12): File {
        val sampleRate = 44100
        val numSamples = sampleRate * durationSec
        val pcmData = ShortArray(numSamples)

        // হালকা কর্ড প্রোগ্রেশন (C4, G4, A4, F4 ফ্রিকোয়েন্সি)
        val notes = floatArrayOf(261.63f, 392.00f, 440.00f, 349.23f)
        val noteSamples = sampleRate * 3

        for (i in 0 until numSamples) {
            val noteIndex = (i / noteSamples) % notes.size
            val freq = notes[noteIndex]
            val t = i.toDouble() / sampleRate
            val env = (0.5 + 0.5 * sin(2.0 * PI * 0.5 * t)).toFloat()
            val sample = (sin(2.0 * PI * freq * t) * 0.14 * env * Short.MAX_VALUE).toInt()
            pcmData[i] = sample.toShort().toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        writePcm16MonoWav(outFile, pcmData, sampleRate)
        return outFile
    }

    /**
     * ভয়েস অডিও ও ব্যাকগ্রাউন্ড মিউজিককে নির্ধারিত ভলিউমে মিশিয়ে নতুন .wav ফাইল তৈরি করে
     */
    fun mixVoiceAndBackgroundMusic(
        voiceFile: File?,
        bgMusicFile: File?,
        outputWavFile: File,
        voiceGain: Float = 1.15f,
        bgGain: Float = 0.22f
    ): File? {
        val targetRate = 44100
        val voicePcm = voiceFile?.takeIf { it.exists() && it.length() > 100L }?.let {
            decodeAudioToMonoPcm16(it, targetRate)
        }
        val bgPcm = bgMusicFile?.takeIf { it.exists() && it.length() > 100L }?.let {
            decodeAudioToMonoPcm16(it, targetRate)
        }

        if (voicePcm == null && bgPcm == null) return null

        val vLen = voicePcm?.size ?: 0
        val bLen = bgPcm?.size ?: 0
        val totalLen = if (vLen > 0) vLen else bLen
        if (totalLen <= 0) return null

        val mixed = ShortArray(totalLen)
        for (i in 0 until totalLen) {
            val vSample = if (voicePcm != null && i < vLen) voicePcm[i] * voiceGain else 0f
            // ব্যাকগ্রাউন্ড মিউজিক ছোট হলে লুপ করে চালানো
            val bSample = if (bgPcm != null && bLen > 0) bgPcm[i % bLen] * bgGain else 0f
            val sum = (vSample + bSample).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            mixed[i] = sum.toShort()
        }

        writePcm16MonoWav(outputWavFile, mixed, targetRate)
        return outputWavFile
    }

    private fun decodeAudioToMonoPcm16(inputFile: File, targetSampleRate: Int): ShortArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val outStream = ByteArrayOutputStream()
        var sourceRate = targetSampleRate
        var sourceChannels = 1

        try {
            extractor.setDataSource(inputFile.absolutePath)
            var trackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    trackIdx = i
                    format = f
                    break
                }
            }
            if (trackIdx < 0 || format == null) return ShortArray(0)

            sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE, targetSampleRate)
            sourceChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT, 1)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0)

            extractor.selectTrack(trackIdx)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuf = codec.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outIndex >= 0) {
                    val outBuf = codec.getOutputBuffer(outIndex)
                    if (outBuf != null && bufferInfo.size > 0) {
                        val chunk = ByteArray(bufferInfo.size)
                        outBuf.get(chunk)
                        outBuf.clear()
                        outStream.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
        } catch (_: Exception) {
            return ShortArray(0)
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }

        val rawBytes = outStream.toByteArray()
        if (rawBytes.size < 2) return ShortArray(0)

        val shortBuf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val rawShorts = ShortArray(shortBuf.remaining())
        shortBuf.get(rawShorts)

        // চ্যানেল Mono-তে রূপান্তর
        val monoLength = rawShorts.size / sourceChannels.coerceAtLeast(1)
        val monoShorts = ShortArray(monoLength)
        for (i in 0 until monoLength) {
            var acc = 0
            for (c in 0 until sourceChannels) {
                acc += rawShorts[i * sourceChannels + c].toInt()
            }
            monoShorts[i] = (acc / sourceChannels.coerceAtLeast(1)).toShort()
        }

        // Sample rate ভিন্ন হলে সহজ রিস্যাম্পলিং
        if (sourceRate == targetSampleRate || monoShorts.isEmpty()) return monoShorts
        val ratio = sourceRate.toDouble() / targetSampleRate.toDouble()
        val resampledLen = (monoShorts.size / ratio).toInt().coerceAtLeast(1)
        return ShortArray(resampledLen) { idx ->
            val srcIdx = (idx * ratio).toInt().coerceIn(0, monoShorts.lastIndex)
            monoShorts[srcIdx]
        }
    }

    private fun writePcm16MonoWav(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataSize = pcm.size * 2
        val header = ByteArray(44)
        val byteRate = sampleRate * 2

        // RIFF header
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        writeIntLE(header, 4, 36 + dataSize)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        // fmt chunk
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        writeIntLE(header, 16, 16)
        writeShortLE(header, 20, 1) // PCM
        writeShortLE(header, 22, 1) // Mono
        writeIntLE(header, 24, sampleRate)
        writeIntLE(header, 28, byteRate)
        writeShortLE(header, 32, 2) // block align
        writeShortLE(header, 34, 16) // bits per sample
        // data chunk
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        writeIntLE(header, 40, dataSize)

        val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in pcm) pcmBytes.putShort(s)

        FileOutputStream(file).use { out ->
            out.write(header)
            out.write(pcmBytes.array())
        }
    }

    private fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }
}
