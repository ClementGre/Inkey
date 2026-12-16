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
 * Records from the microphone into memory, then transcribes the whole clip with Parakeet.
 * Recording first and transcribing after is what gives the accuracy; there is no live text.
 */
class ParakeetEngine(private val context: Context) : DictationEngine {
    @Volatile private var recording = false
    @Volatile private var cancelled = false
    private var thread: Thread? = null
    private var recognizer: OfflineRecognizer? = null
    private val lock = Object()

    override val isActive get() = recording

    /** Loads the model ahead of time, so the first dictation doesn't wait for it. */
    fun warmUp() {
        Thread { runCatching { loadedRecognizer() } }.start()
    }

    private fun loadedRecognizer(): OfflineRecognizer = synchronized(lock) {
        recognizer ?: ParakeetModel.recognizer(context).also { recognizer = it }
    }

    @SuppressLint("MissingPermission") // Checked by the caller before starting.
    override fun start(language: String, listener: DictationListener) {
        if (!ParakeetModel.isInstalled(context)) {
            listener.onError("Download the Parakeet model in Inkey settings")
            return
        }
        recording = true
        cancelled = false
        listener.onListening(0f)
        thread = Thread {
            val minBuf = AudioRecord.getMinBufferSize(ParakeetModel.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                ParakeetModel.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, ParakeetModel.SAMPLE_RATE / 5 * 2),
            )
            val samples = FloatArrayBuilder()
            val chunk = ShortArray(ParakeetModel.SAMPLE_RATE / 20) // 50 ms
            var level = 0f
            var heardSpeech = false
            var silentMs = 0
            try {
                rec.startRecording()
                // Load the model while the person talks.
                Thread { runCatching { loadedRecognizer() } }.start()
                while (recording) {
                    val n = rec.read(chunk, 0, chunk.size)
                    if (n <= 0) continue
                    var sum = 0.0
                    for (i in 0 until n) {
                        val f = chunk[i] / 32768f
                        samples.add(f)
                        sum += f * f
                    }
                    val rms = sqrt(sum / n).toFloat()
                    level = 0.7f * level + 0.3f * (rms * 12f).coerceIn(0f, 1f)
                    listener.onListening(level)
                    // Stop by itself after a long silence once something was said, or after 2 minutes.
                    if (rms > 0.02f) {
                        heardSpeech = true
                        silentMs = 0
                    } else {
                        silentMs += 50
                    }
                    if ((heardSpeech && silentMs > AUTO_STOP_SILENCE_MS) || samples.size > ParakeetModel.SAMPLE_RATE * 120) {
                        recording = false
                    }
                }
            } catch (e: Exception) {
                listener.onError("Microphone error: ${e.message}")
                return@Thread
            } finally {
                runCatching { rec.stop() }
                rec.release()
            }
            if (cancelled) return@Thread
            if (!heardSpeech) {
                listener.onFinal("")
                return@Thread
            }
            listener.onTranscribing()
            try {
                val r = loadedRecognizer()
                val stream = r.createStream()
                stream.acceptWaveform(samples.toArray(), ParakeetModel.SAMPLE_RATE)
                r.decode(stream)
                val text = r.getResult(stream).text.trim()
                stream.release()
                if (!cancelled) listener.onFinal(text)
            } catch (e: Exception) {
                listener.onError("Transcription failed: ${e.message}")
            }
        }.also { it.start() }
    }

    override fun finish() {
        recording = false
    }

    override fun cancel() {
        cancelled = true
        recording = false
    }

    override fun release() {
        cancel()
        synchronized(lock) {
            recognizer?.release()
            recognizer = null
        }
    }

    private companion object {
        const val AUTO_STOP_SILENCE_MS = 4_000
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

    fun toArray(): FloatArray = data.copyOf(size)
}
