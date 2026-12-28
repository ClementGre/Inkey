package io.github.clementgre.inkey.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import io.github.clementgre.inkey.core.EndOfSpeech
import io.github.clementgre.inkey.core.LiveTranscript
import io.github.clementgre.inkey.core.SpokenWord
import io.github.clementgre.inkey.core.lostWords
import io.github.clementgre.inkey.core.quietestPoint
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.sqrt

/**
 * NVIDIA Parakeet TDT 0.6B v3 (int8), 25 European languages with automatic detection,
 * run on the phone by sherpa-onnx. About 490 MB to download, 640 MB on disk.
 */
object ParakeetModel {
    private const val NAME = "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8"
    const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$NAME.tar.bz2"
    private val FILES = listOf("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt")

    fun dir(context: Context) = File(context.filesDir, "models/parakeet-v3")

    fun isInstalled(context: Context) = FILES.all { File(dir(context), it).let { f -> f.isFile && f.length() > 0 } }

    fun delete(context: Context) {
        dir(context).deleteRecursively()
    }

    /** Downloads and unpacks the model. [onProgress] gets 0..1. Blocking: call off the main thread. */
    fun download(context: Context, onProgress: (Float) -> Unit) {
        val target = dir(context)
        val tmp = File(context.filesDir, "models/parakeet-v3.partial").apply { deleteRecursively(); mkdirs() }
        var conn = URL(URL).openConnection() as HttpURLConnection
        // GitHub redirects release downloads to its asset host.
        var redirects = 0
        while (conn.responseCode in 300..399 && redirects++ < 5) {
            val next = conn.getHeaderField("Location")
            conn.disconnect()
            conn = URL(next).openConnection() as HttpURLConnection
        }
        if (conn.responseCode != 200) throw java.io.IOException("Download failed (${conn.responseCode})")
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: 488_000_000L
        try {
            val counting = object : java.io.FilterInputStream(BufferedInputStream(conn.inputStream, 1 shl 16)) {
                var read = 0L
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { if (it > 0) { read += it; onProgress((read.toFloat() / total).coerceAtMost(1f)) } }
            }
            TarArchiveInputStream(BZip2CompressorInputStream(counting)).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val name = entry.name.substringAfterLast('/')
                    if (entry.isDirectory || name !in FILES) continue
                    File(tmp, name).outputStream().use { tar.copyTo(it, 1 shl 16) }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (!FILES.all { File(tmp, it).isFile }) throw java.io.IOException("The archive was incomplete")
        target.deleteRecursively()
        target.parentFile?.mkdirs()
        if (!tmp.renameTo(target)) throw java.io.IOException("Could not install the model")
    }

    fun recognizer(context: Context): OfflineRecognizer {
        val d = dir(context)
        val config = OfflineRecognizerConfig().apply {
            featConfig = FeatureConfig().apply {
                sampleRate = SAMPLE_RATE
                featureDim = 80
            }
            modelConfig = OfflineModelConfig().apply {
                transducer = OfflineTransducerModelConfig().apply {
                    encoder = File(d, "encoder.int8.onnx").path
                    decoder = File(d, "decoder.int8.onnx").path
                    joiner = File(d, "joiner.int8.onnx").path
                }
                tokens = File(d, "tokens.txt").path
                modelType = "nemo_transducer"
                numThreads = 4
            }
            decodingMethod = "greedy_search"
        }
        return OfflineRecognizer(null, config)
    }

    const val SAMPLE_RATE = 16_000
}

/**
 * Records from the microphone into memory and transcribes the whole clip with Parakeet when
 * the person stops: that final pass is what gives the accuracy. While recording, what was said since
 * the last finished sentence is re-transcribed about once a second as a live preview, shown in the
 * field as composing text. [LiveTranscript] decides when a sentence is finished.
 *
 * The final pass never loses the words of the preview: see [Session.finalText].
 */
class ParakeetEngine(private val context: Context) : DictationEngine {
    private var session: Session? = null
    private var recognizer: OfflineRecognizer? = null
    private val lock = Object()

    override val isActive get() = session?.recording == true

    /** Loads the model ahead of time, so the first dictation doesn't wait for it. */
    fun warmUp() {
        Thread { runCatching { loadedRecognizer() } }.start()
    }

    private fun loadedRecognizer(): OfflineRecognizer = synchronized(lock) {
        recognizer ?: ParakeetModel.recognizer(context).also { recognizer = it }
    }

    override fun start(language: String, listener: DictationListener) {
        if (!ParakeetModel.isInstalled(context)) {
            listener.onError("Download the Parakeet model in Inkey settings")
            return
        }
        session?.cancel()
        listener.onListening(0f)
        session = Session(listener).also { it.start() }
    }

    override fun finish() {
        session?.recording = false
    }

    override fun stayAwake() {
        session?.stayAwake()
    }

    override fun cancel() {
        session?.cancel()
    }

    override fun release() {
        cancel()
        synchronized(lock) {
            recognizer?.release()
            recognizer = null
        }
    }

    private fun transcribe(r: OfflineRecognizer, audio: FloatArray): List<SpokenWord> {
        val stream = r.createStream()
        try {
            stream.acceptWaveform(audio, RATE)
            r.decode(stream)
            val result = r.getResult(stream)
            return SpokenWord.join(result.tokens.toList(), result.timestamps.toList(), result.durations.toList())
        } finally {
            stream.release()
        }
    }

    /** One dictation, from the start of the recording to its final text. */
    private inner class Session(private val listener: DictationListener) {
        @Volatile var recording = true
        @Volatile private var cancelled = false
        private val samples = FloatArrayBuilder()
        private val endOfSpeech = EndOfSpeech(PAUSE_SECONDS.toFloat())

        // Written by the preview thread, and read once it's done.
        private val transcript = LiveTranscript()
        private var locked = 0 // Samples whose text is locked.
        private var liveText = ""

        fun start() = Thread(::run).start()

        fun cancel() {
            cancelled = true
            recording = false
        }

        fun stayAwake() = endOfSpeech.onActivity(synchronized(samples) { samples.size }.toFloat() / RATE)

        private fun run() {
            val preview = Thread(::previewLoop)
            try {
                record(onStarted = preview::start)
            } catch (e: Exception) {
                if (!cancelled) listener.onError("Microphone error: ${e.message}")
                return
            } finally {
                recording = false
            }
            if (cancelled) return
            listener.onTranscribing()
            // A preview still decoding would slow the final pass down: wait for it.
            preview.join()
            if (cancelled) return
            try {
                val text = finalText(loadedRecognizer())
                if (!cancelled) listener.onFinal(text)
            } catch (e: Exception) {
                if (!cancelled) listener.onError("Transcription failed: ${e.message}")
            }
        }

        @SuppressLint("MissingPermission") // Checked by the caller before starting.
        private fun record(onStarted: () -> Unit) {
            val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, RATE / 5 * 2),
            )
            val chunk = ShortArray(RATE / 20) // 50 ms
            var level = 0f
            try {
                rec.startRecording()
                // Load the model while the person talks, then preview what was said so far.
                onStarted()
                while (recording) {
                    val n = rec.read(chunk, 0, chunk.size)
                    if (n < 0) throw java.io.IOException("recording stopped ($n)")
                    if (n == 0) continue
                    var sum = 0.0
                    synchronized(samples) {
                        for (i in 0 until n) {
                            val f = chunk[i] / 32768f
                            samples.add(f)
                            sum += f * f
                        }
                    }
                    val rms = sqrt(sum / n).toFloat()
                    level = 0.7f * level + 0.3f * (rms * 12f).coerceIn(0f, 1f)
                    listener.onListening(level)
                    val time = samples.size.toFloat() / RATE
                    endOfSpeech.onVolume(rms, time)
                    if (endOfSpeech.isOver(time) || time > MAX_SECONDS) recording = false
                }
            } finally {
                runCatching { rec.stop() }
                rec.release()
            }
        }

        /**
         * Live preview: re-transcribes the audio after the locked sentences, back to back, as long as
         * recording lasts. Each pass takes a fraction of that audio's length, so the preview trails
         * speech by a second or so, however long the dictation is.
         */
        private fun previewLoop() {
            val r = runCatching { loadedRecognizer() }.getOrNull() ?: return
            var lastSize = 0
            while (recording && !cancelled) {
                val audio = synchronized(samples) {
                    if (samples.size - lastSize < RATE / 2) null else samples.toArray(from = locked)
                }
                if (audio == null) {
                    Thread.sleep(100)
                    continue
                }
                lastSize = locked + audio.size
                val words = runCatching { transcribe(r, audio) }.getOrNull() ?: return
                liveText = transcript.textWith(words)
                if (recording && !cancelled && liveText.isNotEmpty()) listener.onPartial(liveText)
                endOfSpeech.onTranscribed(words.lastOrNull()?.let { locked.toFloat() / RATE + it.end }, lastSize.toFloat() / RATE)
                val done = transcript.update(words, audio.size.toFloat() / RATE) { from, to -> quietestPoint(audio, RATE, from, to) }
                if (done != null) locked += (done * RATE).toInt().coerceIn(0, audio.size)
            }
        }

        /**
         * One pass over the whole recording, except when it's too long for that, or when the pass
         * dropped words that the preview had: then the preview's text, completed to the end.
         */
        private fun finalText(r: OfflineRecognizer): String {
            if (samples.size <= RATE * FULL_PASS_SECONDS) {
                val full = transcribe(r, samples.toArray()).joinToString(" ") { it.text }
                if (!lostWords(full, liveText)) return full
            }
            val completed = transcript.textWith(transcribe(r, samples.toArray(from = locked)))
            return if (lostWords(completed, liveText)) liveText else completed
        }
    }

    private companion object {
        const val RATE = ParakeetModel.SAMPLE_RATE
        const val MAX_SECONDS = 600f
        const val FULL_PASS_SECONDS = 120
    }
}

private class FloatArrayBuilder {
    private var data = FloatArray(16_000 * 10)
    var size = 0
        private set

    fun add(f: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = f
    }

    fun toArray(from: Int = 0): FloatArray = data.copyOfRange(from, size)
}
