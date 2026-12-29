package io.github.lector81.suplus

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import io.github.lector81.suplus.core.VoiceReply

/** Okno sterowania glosem. */
sealed interface VoiceState {
    data object Off : VoiceState
    data class Listening(val text: String = "") : VoiceState
    /** listening = panel czeka na odpowiedz takze glosem. */
    data class Reply(val heard: String, val reply: VoiceReply, val listening: Boolean = false) : VoiceState
}

/** Zamienia mowe na tekst usluga rozpoznawania z tabletu (zwykle Google). Slucha tylko po dotknieciu mikrofonu. Wolac na glownym watku. */
class Voice(private val context: Context, private val guard: Guard, private val onPartial: (String) -> Unit, private val onText: (List<String>) -> Unit, private val onError: (String) -> Unit) {
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val timeout = Runnable { fail("Nic nie usłyszałem.") }

    fun start() {
        stop()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return onError("Ten tablet nie ma rozpoznawania mowy. Zainstaluj lub włącz aplikację Google.")
        guard.step(this, "rozpoznawanie mowy")
        try {
            open()
        } catch (e: RuntimeException) {                      // np. telewizor odmawia dostepu do uslugi
            Log.w("Suplus", "rozpoznawanie mowy", e)
            fail("To urządzenie nie pozwala aplikacjom na rozpoznawanie mowy.")
        }
    }

    private fun open() {
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(b: Bundle?) { if (recognizer === r) texts(b).firstOrNull()?.takeIf { it.isNotBlank() }?.let(onPartial) }
            override fun onResults(b: Bundle?) {
                if (recognizer !== r) return
                val t = texts(b).filter { it.isNotBlank() }
                stop()
                if (t.isEmpty()) onError("Nic nie usłyszałem.") else onText(t)
            }

            override fun onError(error: Int) {
                if (recognizer !== r) return
                Log.w("Suplus", "rozpoznawanie mowy: $error")
                fail(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Nic nie usłyszałem."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Rozpoznawanie mowy wymaga internetu."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Zezwól na mikrofon także aplikacji Google w ustawieniach Androida."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mikrofon jest zajęty. Spróbuj jeszcze raz."
                        12, 13 -> "Dodaj język polski w ustawieniach rozpoznawania mowy tabletu."
                        else -> "Rozpoznawanie mowy nie zadziałało (kod $error)."
                    }
                )
            }

            override fun onReadyForSpeech(b: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(v: Float) = Unit
            override fun onBufferReceived(b: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(type: Int, b: Bundle?) = Unit
        })
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        )
        main.postDelayed(timeout, 15_000)
    }

    fun stop() {
        main.removeCallbacks(timeout)
        val r = recognizer ?: return guard.done(this)
        recognizer = null
        runCatching { r.cancel() }
        runCatching { r.destroy() }
        guard.done(this)
    }

    private fun fail(text: String) {
        stop()
        onError(text)
    }

    private fun texts(b: Bundle?): List<String> = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
}
