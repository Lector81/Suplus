package io.github.lector81.suplus

import android.annotation.SuppressLint
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import io.github.lector81.suplus.core.amplify
import io.github.lector81.suplus.core.loudness
import kotlin.concurrent.thread

/**
 * Wykrywa haslo "OK Supla" na samym tablecie - dzwiek nie opuszcza urzadzenia i nie jest zapisywany.
 * Model: sherpa-onnx, gigaspeech 3.3M (Apache-2.0). Slucha po angielsku, dlatego assets/haslo/hasla.txt zawiera warianty dobrane do polskiej wymowy.
 */
class WakeWord(private val assets: AssetManager, private val guard: Guard, private val onHeard: () -> Unit, private val onLevel: (Double) -> Unit, private val onError: (String) -> Unit) : Wake {
    @Volatile override var meter = false
    @Volatile override var gain = 0
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turn = 0
    private var worker: Thread? = null

    override val running get() = worker != null

    /** Wymaga zgody na mikrofon. Wolac na glownym watku. */
    override fun start() {
        if (worker != null) return
        val my = ++turn
        guard.begin()
        main.postDelayed({ if (my == turn) guard.end() }, Guard.TRIAL)
        worker = thread(name = "haslo", isDaemon = true, priority = Thread.NORM_PRIORITY - 1) {
            val me = Any()
            try {
                listen(my, me)
            } catch (e: Throwable) {                          // takze brak biblioteki dla procesora tabletu
                Log.w("Suplus", "haslo", e)
                main.post {
                    if (my == turn) {
                        worker = null
                        guard.end()
                        onError("Nasłuch hasła „OK Supla” nie działa na tym tablecie.")
                    }
                }
            } finally {
                guard.done(me)
            }
        }
    }

    /** Oddaje mikrofon (czeka chwile, zeby rozpoznawanie mowy dostalo go wolnego). */
    override fun stop() {
        turn++
        guard.end()
        val w = worker ?: return
        worker = null
        w.join(400)
    }

    @SuppressLint("MissingPermission")
    private fun listen(my: Int, me: Any) {
        guard.step(me, "ładowanie rozpoznawania „OK Supla”")
        val detector = Detector(assets)
        try {
            if (my != turn) return
            guard.step(me, "włączanie mikrofonu dla „OK Supla”")
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE),
            )
            try {
                check(rec.state == AudioRecord.STATE_INITIALIZED) { "mikrofon niedostepny" }
                rec.startRecording()
                guard.step(me, "nasłuch „OK Supla”")
                val buf = ShortArray(RATE / 10)
                while (my == turn) {
                    val n = rec.read(buf, 0, buf.size)
                    check(n >= 0) { "blad mikrofonu $n" }
                    amplify(buf, n, gain)
                    if (meter && n > 0) loudness(buf, n).let { db -> main.post { if (my == turn) onLevel(db) } }
                    if (n > 0 && detector.feed(buf, n) && my == turn) {
                        main.post { if (my == turn) onHeard() }
                        return
                    }
                }
            } finally {
                guard.step(me, "wyłączanie mikrofonu po „OK Supla”")
                runCatching { rec.stop() }
                rec.release()
            }
        } finally {
            detector.release()
        }
    }

    class Detector(assets: AssetManager) {
        private val spotter = KeywordSpotter(
            assets,
            KeywordSpotterConfig(
                featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(encoder = "$DIR/encoder.onnx", decoder = "$DIR/decoder.onnx", joiner = "$DIR/joiner.onnx"),
                    tokens = "$DIR/tokens.txt",
                    numThreads = 1,
                ),
                keywordsFile = "$DIR/hasla.txt",
                keywordsScore = 2.0f,
                keywordsThreshold = 0.05f,
            ),
        )
        private val stream = spotter.createStream("")

        /** true = padlo haslo */
        fun feed(samples: ShortArray, n: Int): Boolean {
            stream.acceptWaveform(FloatArray(n) { samples[it] / 32768f }, RATE)
            var heard = false
            while (spotter.isReady(stream)) {
                spotter.decode(stream)
                if (spotter.getResult(stream).keyword.isNotEmpty()) {
                    heard = true
                    spotter.reset(stream)
                }
            }
            return heard
        }

        fun release() {
            stream.release()
            spotter.release()
        }
    }

    companion object {
        const val RATE = 16000
        private const val DIR = "haslo"
    }
}
