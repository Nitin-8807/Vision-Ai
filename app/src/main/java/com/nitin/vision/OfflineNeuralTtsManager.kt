package com.nitin.vision

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

data class NeuralVoicePreset(
    val sid: Int,
    val label: String
)

object OfflineNeuralTtsManager {
    private const val TAG = "OfflineNeuralTTS"

    const val MODEL_FOLDER_NAME = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
    const val MODEL_DOWNLOAD_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2"
    const val MODEL_APPROX_SIZE_MB = 123

    const val ENGINE_NEURAL = "neural"
    const val ENGINE_ELEVENLABS = "elevenlabs"
    const val ENGINE_SYSTEM = "system"

    const val LANG_AUTO = "auto"
    const val LANG_HI = "hi"
    const val LANG_EN = "en"

    const val DEFAULT_SPEAKER_ID = 6 // M2 — Deep AI / Jarvis style
    const val DEFAULT_SPEED = 1.05f
    const val DEFAULT_NUM_STEPS = 8 // UTMOS ~4.52 realistic quality

    private val REQUIRED_FILES = listOf(
        "duration_predictor.int8.onnx",
        "text_encoder.int8.onnx",
        "vector_estimator.int8.onnx",
        "vocoder.int8.onnx",
        "tts.json",
        "unicode_indexer.bin",
        "voice.bin"
    )

    // Verified voice.bin packing order for Supertonic 3:
    // sid 0..4 = F1..F5, sid 5..9 = M1..M5
    val VOICES: List<NeuralVoicePreset> = listOf(
        NeuralVoicePreset(0, "F1 • Female (Warm & Natural)"),
        NeuralVoicePreset(1, "F2 • Female (Soft & Expressive)"),
        NeuralVoicePreset(2, "F3 • Female (Clear & Bright)"),
        NeuralVoicePreset(3, "F4 • Female (Calm Studio)"),
        NeuralVoicePreset(4, "F5 • Female (Dynamic)"),
        NeuralVoicePreset(5, "M1 • Male (Natural & Crisp)"),
        NeuralVoicePreset(6, "M2 • Male (Deep AI / Jarvis)"),
        NeuralVoicePreset(7, "M3 • Male (Confident Studio)"),
        NeuralVoicePreset(8, "M4 • Male (Warm Narrator)"),
        NeuralVoicePreset(9, "M5 • Male (Smooth & Calm)")
    )

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Volatile
    private var ttsInstance: OfflineTts? = null

    @Volatile
    private var loadedModelPath: String? = null

    @Volatile
    private var activeTrack: AudioTrack? = null

    private val loadLock = Any()
    private val synthLock = Any()
    private val stopRequested = AtomicBoolean(false)
    private val downloadCancelRequested = AtomicBoolean(false)

    @Volatile
    var isDownloading: Boolean = false
        private set

    @Volatile
    var isSpeaking: Boolean = false
        private set

    fun getModelsRootDir(context: Context): File =
        File(context.filesDir, "neural_tts")

    fun getModelDir(context: Context): File =
        File(getModelsRootDir(context), MODEL_FOLDER_NAME)

    fun isModelReady(context: Context): Boolean {
        val dir = getModelDir(context)
        if (!dir.exists() || !dir.isDirectory) return false
        return REQUIRED_FILES.all { name ->
            val f = File(dir, name)
            f.exists() && f.isFile && f.length() > 100L
        }
    }

    fun getInstalledSizeMb(context: Context): Long {
        val dir = getModelDir(context)
        if (!dir.exists()) return 0L
        val totalBytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return totalBytes / (1024L * 1024L)
    }

    fun isLoaded(): Boolean = ttsInstance != null

    fun cancelDownload() {
        downloadCancelRequested.set(true)
    }

    /**
     * Downloads and extracts Supertonic 3 INT8 (~123 MB) into app-private storage.
     * After completion, TTS runs 100% offline with zero network calls.
     */
    suspend fun downloadAndInstallModel(
        context: Context,
        onProgress: (percent: Int, statusText: String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (isDownloading) {
            return@withContext Result.failure(IllegalStateException("Download pehle se chal raha hai."))
        }
        isDownloading = true
        downloadCancelRequested.set(false)

        val rootDir = getModelsRootDir(context).apply { mkdirs() }
        val tempArchive = File(rootDir, "supertonic3_download.tar.bz2.tmp")
        val stagingDir = File(rootDir, "staging_supertonic3")
        val finalDir = getModelDir(context)

        try {
            // Unload existing instance if reinstalling
            releaseEngine()
            stagingDir.deleteRecursively()
            stagingDir.mkdirs()

            onProgress(0, "Connecting to model server...")
            val request = Request.Builder().url(MODEL_DOWNLOAD_URL).build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty download body")
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(tempArchive).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            if (downloadCancelRequested.get()) {
                                throw InterruptedException("Download cancel kiya gaya.")
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0) {
                                val pct = ((downloadedBytes * 82L) / totalBytes).toInt().coerceIn(0, 82)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    val mbDone = downloadedBytes / (1024L * 1024L)
                                    val mbTotal = totalBytes / (1024L * 1024L)
                                    onProgress(pct, "Downloading voice model: $mbDone / $mbTotal MB ($pct%)")
                                }
                            } else {
                                val mbDone = downloadedBytes / (1024L * 1024L)
                                onProgress(40, "Downloading voice model: $mbDone MB...")
                            }
                        }
                    }
                }
            }

            if (downloadCancelRequested.get()) {
                throw InterruptedException("Download cancel kiya gaya.")
            }

            onProgress(85, "Extracting neural voice files (offline setup)...")
            extractTarBz2(tempArchive, stagingDir) {
                if (downloadCancelRequested.get()) {
                    throw InterruptedException("Extraction cancelled.")
                }
            }

            val extractedModelDir = File(stagingDir, MODEL_FOLDER_NAME)
            val candidateDir = if (extractedModelDir.exists() && extractedModelDir.isDirectory) {
                extractedModelDir
            } else {
                stagingDir
            }

            onProgress(95, "Verifying model files...")
            val missing = REQUIRED_FILES.filter { name ->
                val f = File(candidateDir, name)
                !f.exists() || f.length() < 100L
            }
            if (missing.isNotEmpty()) {
                throw IllegalStateException("Model incomplete, missing: ${missing.joinToString()}")
            }

            if (finalDir.exists()) {
                finalDir.deleteRecursively()
            }
            val moved = candidateDir.renameTo(finalDir)
            if (!moved) {
                candidateDir.copyRecursively(finalDir, overwrite = true)
            }

            tempArchive.delete()
            stagingDir.deleteRecursively()

            onProgress(98, "Warming up offline neural engine...")
            ensureLoaded(context)

            onProgress(100, "Offline Neural Voice Ready (24 kHz)")
            Result.success(finalDir)
        } catch (e: Exception) {
            Log.e(TAG, "Model download/install error", e)
            tempArchive.delete()
            stagingDir.deleteRecursively()
            Result.failure(e)
        } finally {
            isDownloading = false
        }
    }

    private fun extractTarBz2(
        archiveFile: File,
        destDir: File,
        checkCancel: () -> Unit
    ) {
        val destCanonical = destDir.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis, true).use { bzis ->
                    TarArchiveInputStream(bzis).use { tis ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            checkCancel()
                            val entry = tis.nextEntry ?: break
                            val outFile = File(destDir, entry.name)
                            // Prevent Zip-Slip path traversal
                            val outCanonical = outFile.canonicalPath
                            if (!outCanonical.startsWith(destCanonical + File.separator) && outCanonical != destCanonical) {
                                continue
                            }
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val count = tis.read(buffer)
                                        if (count == -1) break
                                        fos.write(buffer, 0, count)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun deleteModel(context: Context): Boolean {
        stop()
        releaseEngine()
        return getModelDir(context).deleteRecursively()
    }

    fun ensureLoaded(context: Context): OfflineTts? {
        if (!isModelReady(context)) return null
        val modelDir = getModelDir(context).absolutePath
        synchronized(loadLock) {
            if (ttsInstance != null && loadedModelPath == modelDir) {
                return ttsInstance
            }
            releaseEngineLocked()
            return try {
                val cpuCount = Runtime.getRuntime().availableProcessors()
                val numThreads = cpuCount.coerceIn(2, 4)

                val supertonic = OfflineTtsSupertonicModelConfig(
                    durationPredictor = "$modelDir/duration_predictor.int8.onnx",
                    textEncoder = "$modelDir/text_encoder.int8.onnx",
                    vectorEstimator = "$modelDir/vector_estimator.int8.onnx",
                    vocoder = "$modelDir/vocoder.int8.onnx",
                    ttsJson = "$modelDir/tts.json",
                    unicodeIndexer = "$modelDir/unicode_indexer.bin",
                    voiceStyle = "$modelDir/voice.bin"
                )
                val modelConfig = OfflineTtsModelConfig(
                    supertonic = supertonic,
                    numThreads = numThreads,
                    debug = false,
                    provider = "cpu"
                )
                val config = OfflineTtsConfig(
                    model = modelConfig,
                    maxNumSentences = 1,
                    silenceScale = 0.18f
                )
                val engine = OfflineTts(assetManager = null, config = config)
                ttsInstance = engine
                loadedModelPath = modelDir
                Log.i(TAG, "Supertonic 3 loaded! sr=${engine.sampleRate()}, speakers=${engine.numSpeakers()}, threads=$numThreads")
                engine
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize Sherpa-ONNX Supertonic 3", t)
                null
            }
        }
    }

    fun detectLanguage(text: String, preferredMode: String): String {
        return when (preferredMode) {
            LANG_HI -> LANG_HI
            LANG_EN -> LANG_EN
            else -> {
                val hasDevanagari = text.any { ch -> ch in '\u0900'..'\u097F' }
                if (hasDevanagari) LANG_HI else LANG_EN
            }
        }
    }

    /**
     * Strips markdown formatting / raw URLs so neural TTS reads naturally.
     */
    fun cleanTextForSpeech(raw: String): String {
        return raw
            .replace(Regex("https?://\\S+"), "link")
            .replace(Regex("```[\\s\\S]*?```"), "")
            .replace(Regex("[*_`#~|]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Synthesizes and streams audio through AudioTrack in real time.
     * Blocks the calling IO thread until playback completes or stop() is called.
     * Returns true if neural speech ran successfully, false if caller should fallback.
     */
    fun speakBlocking(
        context: Context,
        rawText: String,
        speakerId: Int = DEFAULT_SPEAKER_ID,
        speed: Float = DEFAULT_SPEED,
        numSteps: Int = DEFAULT_NUM_STEPS,
        langMode: String = LANG_AUTO,
        onStarted: () -> Unit = {},
        onAmplitude: (Float) -> Unit = {},
        onFinished: () -> Unit = {}
    ): Boolean {
        val text = cleanTextForSpeech(rawText)
        if (text.isBlank()) {
            onFinished()
            return true
        }

        val engine = ensureLoaded(context) ?: return false
        stopRequested.set(false)

        val safeSid = speakerId.coerceIn(0, (engine.numSpeakers() - 1).coerceAtLeast(0))
        val safeSpeed = speed.coerceIn(0.6f, 1.8f)
        val safeSteps = numSteps.coerceIn(3, 16)
        val lang = detectLanguage(text, langMode)
        val sampleRate = engine.sampleRate().let { if (it > 0) it else 24000 }

        var track: AudioTrack? = null
        var shouldInvokeFinished = false
        synchronized(synthLock) {
            if (stopRequested.get()) {
                onFinished()
                return true
            }
            try {
                val minBufBytes = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(sampleRate / 2)

                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBufBytes * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                activeTrack = track
                track?.play()
                isSpeaking = true
                onStarted()

                val genConfig = GenerationConfig(
                    silenceScale = 0.18f,
                    speed = safeSpeed,
                    sid = safeSid,
                    numSteps = safeSteps,
                    extra = mapOf("lang" to lang)
                )

                var streamedAny = false
                val audio = engine.generateWithConfigAndCallback(text, genConfig) { samples ->
                    if (stopRequested.get()) {
                        0 // Immediately abort native inference
                    } else {
                        if (samples.isNotEmpty()) {
                            streamedAny = true
                            writeFloatChunkToTrack(track, samples, onAmplitude)
                        }
                        1
                    }
                }

                // Some backends return samples only in the final GeneratedAudio object
                if (!streamedAny && !stopRequested.get() && audio.samples.isNotEmpty()) {
                    writeFloatChunkToTrack(track, audio.samples, onAmplitude)
                }

                // Wait briefly for remaining PCM buffer to finish playing if not interrupted
                if (!stopRequested.get()) {
                    try {
                        track?.flush()
                        Thread.sleep(120)
                    } catch (_: InterruptedException) {}
                }
                shouldInvokeFinished = true
                return true
            } catch (t: Throwable) {
                Log.e(TAG, "Neural synthesis/playback error", t)
                shouldInvokeFinished = stopRequested.get()
                return stopRequested.get()
            } finally {
                isSpeaking = false
                onAmplitude(0f)
                try {
                    track?.let {
                        if (it.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            it.pause()
                            it.flush()
                            it.stop()
                        }
                        it.release()
                    }
                } catch (_: Exception) {}
                if (activeTrack === track) {
                    activeTrack = null
                }
                if (shouldInvokeFinished) {
                    onFinished()
                }
            }
        }
    }

    private fun writeFloatChunkToTrack(
        track: AudioTrack?,
        samples: FloatArray,
        onAmplitude: (Float) -> Unit
    ) {
        if (track == null || samples.isEmpty()) return
        val pcmChunkSize = 2048
        val pcm = ShortArray(minOf(pcmChunkSize, samples.size))
        var offset = 0
        while (offset < samples.size && !stopRequested.get()) {
            val count = minOf(pcm.size, samples.size - offset)
            var sumSq = 0.0
            for (i in 0 until count) {
                val s = samples[offset + i].coerceIn(-1f, 1f)
                sumSq += (s * s).toDouble()
                pcm[i] = (s * 32767f).toInt().toShort()
            }
            val rms = sqrt(sumSq / count).toFloat()
            // Scale slightly so hologram mouth animates vividly on normal speech
            onAmplitude((rms * 4.2f).coerceIn(0f, 1f))
            val written = track.write(pcm, 0, count)
            if (written < 0) break
            offset += count
        }
    }

    fun stop() {
        stopRequested.set(true)
        isSpeaking = false
        try {
            activeTrack?.let {
                it.pause()
                it.flush()
                it.stop()
            }
        } catch (_: Exception) {}
    }

    fun releaseEngine() {
        synchronized(loadLock) {
            releaseEngineLocked()
        }
    }

    private fun releaseEngineLocked() {
        try {
            ttsInstance?.free()
        } catch (_: Exception) {}
        ttsInstance = null
        loadedModelPath = null
    }
}
