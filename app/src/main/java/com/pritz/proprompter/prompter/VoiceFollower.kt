package com.pritz.proprompter.prompter

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Continuous speech recognition that reports the words being spoken,
 * so the prompter can follow the presenter instead of scrolling at a fixed speed.
 */
class VoiceFollower(private val ctx: Context, private val onWords: (List<String>) -> Unit) {
    private var sr: SpeechRecognizer? = null
    private var running = false
    private val handler = Handler(Looper.getMainLooper())

    private val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 6000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 6000L)
        putExtra("android.speech.extra.DICTATION_MODE", true)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) = emit(partialResults)
        override fun onResults(results: Bundle?) {
            emit(results); handler.postDelayed({ listen() }, 60)
        }
        override fun onError(error: Int) {
            handler.postDelayed({ listen() }, 350)
        }
    }

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun start() {
        if (running || !available) return
        running = true
        sr = SpeechRecognizer.createSpeechRecognizer(ctx).apply { setRecognitionListener(listener) }
        listen()
    }

    private fun listen() {
        if (!running) return
        try { sr?.startListening(intent) } catch (_: Exception) {}
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        try { sr?.destroy() } catch (_: Exception) {}
        sr = null
    }

    private fun emit(b: Bundle?) {
        val text = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
        onWords(text.split(Regex("\\s+")).filter { it.isNotBlank() })
    }
}

data class Word(val norm: String, val start: Int)

private val TOKEN = Regex("""\[[^\]]*\]|[\p{L}\p{N}']+""")

fun normalizeWord(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

fun tokenize(text: String): List<Word> =
    TOKEN.findAll(text).filter { !it.value.startsWith("[") }
        .map { Word(normalizeWord(it.value), it.range.first) }
        .filter { it.norm.isNotEmpty() }
        .toList()

/** Finds where the last few heard words sit in the script, searching near the current position. */
fun matchWords(words: List<Word>, from: Int, heard: List<String>): Int {
    val h = heard.map(::normalizeWord).filter { it.isNotEmpty() }.takeLast(4)
    if (h.isEmpty() || words.isEmpty()) return -1
    for (n in minOf(3, h.size) downTo 1) {
        val tail = h.takeLast(n)
        val lo = (from - 3).coerceAtLeast(0)
        val hi = minOf(words.size - n, from + if (n == 1) 10 else 60)
        if (hi < lo) continue
        for (i in lo..hi) {
            var ok = true
            for (k in 0 until n) if (words[i + k].norm != tail[k]) { ok = false; break }
            if (ok) return i + n - 1
        }
    }
    return -1
}
