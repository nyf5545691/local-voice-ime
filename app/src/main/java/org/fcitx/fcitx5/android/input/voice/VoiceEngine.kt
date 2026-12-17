/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Local Voice IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.content.res.AssetManager
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.HomophoneReplacerConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import timber.log.Timber
import java.io.File
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Process-wide holder of the on-device speech recognizer.
 *
 * Everything runs locally: the built-in model is read straight from the APK's assets, an
 * optionally downloaded model (the fine-tuned one) from the app's private storage, and neither
 * audio nor text leaves the device (the app's only network use is downloading an optional
 * model, see `docs/PRIVACY.md`).
 *
 * All native calls are confined to a single thread; the recognizer is loaded lazily on first use
 * and freed again after a few idle minutes, as it takes ~250 MB of memory.
 */
object VoiceEngine {

    const val SAMPLE_RATE = 16000

    /** Longer utterances are cut at this length, even without a pause. */
    const val MAX_SPEECH_SECONDS = 20f

    /** Window size (in samples) expected by the VAD model. */
    const val VAD_WINDOW = 512

    private val preferTuned by AppPrefs.getInstance().voiceInput.voiceTuned

    /**
     * The model to recognize with now: the fine-tuned one when it is installed and wanted,
     * else the built-in one, which is always there (see [VoiceModels.recognition]).
     */
    private fun model(context: Context) = VoiceModels.recognition(
        VoiceModels.SenseVoice,
        VoiceModels.tuned(context).versions.value.current.model.takeIf { VoiceModels.isInstalled(context, it) },
        preferTuned
    )

    /** The model [recognizer] was made from. */
    @Volatile
    private var loaded: VoiceModel? = null

    /** Id of the model that transcribes, for what is recorded about an utterance. */
    val modelId get() = (loaded ?: VoiceModels.SenseVoice).id

    /** Small enough (2 MB) to be part of the APK. */
    private const val VAD_MODEL = "voice/silero_vad.onnx"

    /** The recognizer is freed after being unused for this long. */
    private const val IDLE_RELEASE_MINUTES = 5L

    private val executor = ScheduledThreadPoolExecutor(1) { r ->
        Thread(r, "voice-engine").apply { isDaemon = true }
    }.apply { removeOnCancelPolicy = true }

    private val dispatcher = executor.asCoroutineDispatcher()

    private var idleRelease: ScheduledFuture<*>? = null

    // must be called on the engine thread
    private fun touch() {
        idleRelease?.cancel(false)
        idleRelease = executor.schedule(::releaseNow, IDLE_RELEASE_MINUTES, TimeUnit.MINUTES)
    }

    private fun releaseNow() {
        if (recognizer != null) VoiceDiagnostics.log("model_release")
        recognizer?.release()
        recognizer = null
        loaded = null
    }

    @Volatile
    private var recognizer: OfflineRecognizer? = null

    /** Whether the model is in memory; if not, the next session has to wait for [ensureLoaded]. */
    val isLoaded get() = recognizer != null

    /** A speech model is always available: the built-in one ships with the APK. */
    fun isAvailable(context: Context) = true

    private val numThreads: Int
        get() = if (Runtime.getRuntime().availableProcessors() >= 8) 4 else 2

    /** Recheck demand on the worker; an already running native load is never interrupted. */
    suspend fun ensureLoaded(
        context: Context,
        needed: () -> Boolean = { true }
    ): Boolean = withContext(dispatcher) {
        VoiceModelLoad.run(needed) { load(context) }
    }

    /**
     * Return the homophone-replacer config, addressing its files the way sherpa-onnx
     * expects for the active recognizer: through the asset manager for a bundled model,
     * as absolute paths (extracted to private storage) for a downloaded one. Sherpa-onnx
     * aborts the whole process when ReadFile is handed an absolute path while an asset
     * manager is set (k2-fsa/sherpa-onnx#2562) — mixing the two is what crashed
     * v20261216-4 on device the moment the recognizer was constructed.
     */
    private fun homophoneReplacerConfig(
        context: Context,
        assets: AssetManager?
    ): HomophoneReplacerConfig {
        if (assets != null) {
            return try {
                for (name in listOf("lexicon.txt", "replace.fst")) {
                    assets.open("voice/hr/$name").use { /* existence check */ }
                }
                HomophoneReplacerConfig(
                    lexicon = "voice/hr/lexicon.txt",
                    ruleFsts = "voice/hr/replace.fst"
                )
            } catch (e: Throwable) {
                Timber.w(e, "homophone replacer assets unavailable; running without it")
                HomophoneReplacerConfig()
            }
        }
        val outDir = File(context.filesDir, "voice/hr")
        val names = listOf("lexicon.txt", "replace.fst")
        try {
            outDir.mkdirs()
            val appAssets = context.applicationContext.assets
            for (name in names) {
                val out = File(outDir, name)
                var stale = !out.exists()
                if (!stale) {
                    appAssets.open("voice/hr/$name").use { input ->
                        stale = input.available().toLong() != out.length()
                    }
                }
                if (stale) {
                    appAssets.open("voice/hr/$name").use { input ->
                        out.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
        } catch (e: Throwable) {
            Timber.w(e, "homophone replacer assets unavailable; running without it")
            return HomophoneReplacerConfig()
        }
        return HomophoneReplacerConfig(
            lexicon = File(outDir, "lexicon.txt").absolutePath,
            ruleFsts = File(outDir, "replace.fst").absolutePath
        )
    }

    // must be called on the engine thread
    private fun load(context: Context) {
        touch()
        val model = model(context)
        if (recognizer != null && loaded?.id == model.id) return
        // the user chose the other model since, or it was updated
        releaseNow()
        val t0 = SystemClock.elapsedRealtime()
        val dir = VoiceModels.dir(context, model)
        // a bundled model is read straight out of the APK (the .onnx suffix is uncompressed);
        // a downloaded one is read from the app's private storage
        val assets = model.assetDir?.let { context.applicationContext.assets }
        fun path(name: String) = model.assetDir?.let { "$it/$name" } ?: File(dir, name).path
        val config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                senseVoice = OfflineSenseVoiceModelConfig(
                    model = path("model.int8.onnx"),
                    // auto-detect, so that Mandarin, English and code-switching all work
                    language = "auto",
                    // spoken numbers -> digits, and punctuation
                    useInverseTextNormalization = true
                ),
                tokens = path("tokens.txt"),
                numThreads = numThreads,
                provider = "cpu"
            ),
            // homophone replacer: pronunciation -> word forcing at decode time,
            // catches every homophone spelling of the curated safe words
            hr = homophoneReplacerConfig(context, assets)
        )
        // the homophone replacer must never take recognition down with it: if the
        // replacer's lexicon or rule fst upsets sherpa's loader, retry without it and
        // let the rule table and MacBERT corrector still do their job
        recognizer = if (config.hr == HomophoneReplacerConfig()) {
            OfflineRecognizer(assets, config)
        } else {
            try {
                OfflineRecognizer(assets, config)
            } catch (e: Throwable) {
                Timber.w(e, "voice load with homophone replacer failed; retrying without it")
                OfflineRecognizer(assets, config.copy(hr = HomophoneReplacerConfig()))
            }
        }
        loaded = model
        Timber.i("Voice recognizer ${model.id} loaded in ${SystemClock.elapsedRealtime() - t0} ms")
    }

    /**
     * Transcribe a whole utterance. Returns an empty string when nothing was recognized.
     *
     * The model is loaded again if it was freed meanwhile: a session can outlast the idle
     * release (the space bar held through minutes of silence), and what is said after that must
     * not come back as "nothing recognized".
     */
    suspend fun transcribe(context: Context, samples: FloatArray): String = withContext(dispatcher) {
        if (recognizer == null) {
            VoiceDiagnostics.log("model_reload")
            try {
                load(context)
            } catch (e: Throwable) {
                throw VoiceException(VoiceException.Kind.ModelLoadFailed, e)
            }
        }
        val r = recognizer ?: throw VoiceException(VoiceException.Kind.ModelLoadFailed)
        touch()
        val t0 = SystemClock.elapsedRealtime()
        // denoise noisy audio and lift quiet speech before the models see it;
        // fails safe: any problem here returns the raw samples
        val conditioned = VoiceEnhance.process(context, samples)
        val stream = r.createStream()
        val text = try {
            stream.acceptWaveform(conditioned, SAMPLE_RATE)
            r.decode(stream)
            r.getResult(stream).text
        } finally {
            stream.release()
        }
        val elapsed = SystemClock.elapsedRealtime() - t0
        val audioMs = samples.size * 1000L / SAMPLE_RATE
        Timber.d("Voice decode: audio=${audioMs}ms elapsed=${elapsed}ms rtf=${"%.3f".format(elapsed.toFloat() / audioMs.coerceAtLeast(1))}")
        VoiceText.normalize(text)
    }

    /**
     * Create a voice activity detector. Caller owns the instance and must `release()` it.
     *
     * @param minSilence trailing silence (seconds) that ends an utterance
     */
    fun createVad(context: Context, minSilence: Float): Vad = Vad(
        context.applicationContext.assets,
        VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = VAD_MODEL,
                threshold = 0.5f,
                minSilenceDuration = minSilence,
                minSpeechDuration = 0.25f,
                windowSize = VAD_WINDOW,
                maxSpeechDuration = MAX_SPEECH_SECONDS
            ),
            sampleRate = SAMPLE_RATE,
            numThreads = 1
        )
    )

    /**
     * Free the recognizer (~250 MB). It will be loaded again on next use.
     */
    fun release() {
        executor.execute(::releaseNow)
    }

    /** Delete [model]. On the engine thread, so that it cannot happen while it is being loaded. */
    suspend fun uninstall(context: Context, model: VoiceModel) = withContext(dispatcher) {
        if (loaded?.id == model.id) releaseNow()
        VoiceModels.delete(context, model)
    }
}
