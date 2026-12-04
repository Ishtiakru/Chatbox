package com.example.agent

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.io.File
import java.util.Locale

/**
 * Voice helpers for the Character Director: speech-to-text (the admin's spoken
 * prompt → text) and text-to-speech (the character's answer → an audio file the
 * video renderer can lip-sync to). Both wrap the platform APIs so the UI stays
 * declarative.
 */

/**
 * Speech-to-text wrapper. Bengali is requested first ([RecognizerIntent.EXTRA_LANGUAGE]
 * = "bn"), falling back to the device default if Bengali isn't installed.
 */
class CharacterStt(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    val isListening: Boolean get() = listening

    /** Start listening. [onResult] gets the transcript (possibly partial), [onError] the failure. */
    fun start(onResult: (String, Boolean) -> Unit, onError: (String) -> Unit) {
        stop()
        val sr = SpeechRecognizer.createSpeechRecognizer(context) ?: run {
            onError("Speech recognizer unavailable on this device.")
            return
        }
        sr.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(r: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(err: Int) {
                listening = false
                val msg = when (err) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "শব্দ শনাক্ত হয়নি — আবার বলুন।"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "শব্দ শনাক্তে সময় নেই — আবার বলুন।"
                    SpeechRecognizer.ERROR_AUDIO -> "অডিও নেই — মic পারমিশন চেক করুন।"
                    SpeechRecognizer.ERROR_CLIENT -> "শনাক্তকারী বন্ধ — আবার চেষ্টা করুন।"
                    SpeechRecognizer.ERROR_SERVER -> "শনাক্তকারী সার্ভার সমস্যা।"
                    SpeechRecognizer.ERROR_NETWORK -> "নেটওয়ার্ক সমস্যা।"
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "নেটওয়ার্ক সময় নেই।"
                    else -> "শব্দ শনাক্ত হয়নি ($err)."
                }
                cleanup()
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                listening = false
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull().orEmpty()
                cleanup()
                if (text.isNotBlank()) onResult(text, false)
                else onError("শব্দ শনাক্ত হয়নি — আবার বলুন।")
            }

            override fun onPartialResults(partial: Bundle?) {
                val list = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = list?.firstOrNull().orEmpty()
                if (text.isNotBlank()) onResult(text, true)
            }

            override fun onEvent(event: Int, params: Bundle?) {}
        })
        recognizer = sr
        listening = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            sr.startListening(intent)
        } catch (_: Exception) {
            listening = false
            cleanup()
            onError("শনাক্তকারী শুরু করতে পারিনি — আবার চেষ্টা করুন।")
        }
    }

    fun stop() {
        listening = false
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
    }

    private fun cleanup() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        listening = false
    }

    fun destroy() = cleanup()
}

/**
 * Text-to-speech wrapper that writes the synthesized speech to a WAV/PCM file
 * so the video renderer can read the samples and drive lip-sync.
 */
class CharacterTts(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false

    fun init(onReady: (Boolean) -> Unit) {
        if (tts != null) {
            ready = true
            onReady(true)
            return
        }
        tts = runCatching { TextToSpeech(context) { status -> ready = status == TextToSpeech.SUCCESS; onReady(ready) } }.getOrNull()
        if (tts == null) {
            ready = false
            onReady(false)
        }
    }

    /**
     * Synthesize [text] to [outFile] (PCM 16-bit, 44.1kHz where supported) and
     * invoke [onDone] with the file (or null on failure).
     */
    fun speakToFile(text: String, outFile: File, onDone: (File?) -> Unit) {
        val t = tts ?: run { onDone(null); return }
        val utteranceId = "char_${outFile.name}"
        t.setOnUtteranceCompletedListener(object : TextToSpeech.OnUtteranceCompletedListener {
            override fun onUtteranceCompleted(id: String?) {
                if (id == utteranceId) {
                    onDone(outFile.takeIf { it.exists() && it.length() > 0 })
                }
            }
        })
        val bundle = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        val ok = t.synthesizeToFile(text, bundle, outFile, utteranceId)
        if (ok != TextToSpeech.SUCCESS) onDone(null)
    }

    fun shutdown() {
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }
}
