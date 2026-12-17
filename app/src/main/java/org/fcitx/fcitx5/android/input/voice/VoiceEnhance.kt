/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Local Voice IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.content.res.AssetManager
import androidx.annotation.VisibleForTesting
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiser
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserDpdfNetModelConfig
import com.k2fsa.sherpa.onnx.OfflineSpeechDenoiserModelConfig
import timber.log.Timber
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Acoustic conditioning before recognition: denoising and quiet-speech gain.
 *
 * - Denoising (DPDFNet2, ~10 MB, bundled, Apache-2.0) runs only when the utterance
 *   actually is noisy: an estimated SNR at or above [SNR_GATE_DB] means the recognizer
 *   sees what it was trained on, and a denoiser's residue can only take accuracy away.
 * - Quiet-speech gain ([normalizeQuietness]) lifts soft-spoken utterances to the level
 *   the models were trained on; it never attenuates, so loud speech is untouched.
 *
 * Both steps run where the samples already sit — on the engine's (or refiner's) worker
 * thread — and every failure returns the input unchanged: conditioning must never eat
 * dictation. See docs/MODELS.md for the measurement that decided the model.
 */
object VoiceEnhance {

    /** Bundled with the APK (uncompressed .onnx); fetched by scripts/fetch-voice-assets.sh. */
    private const val MODEL = "voice/dpdfnet2.onnx"

    /** Estimated SNR at or above this leaves the audio alone. */
    private const val SNR_GATE_DB = 15f

    /** RMS that spoken input is lifted to; normal speech sits around 0.05-0.15. */
    private const val TARGET_RMS = 0.035f

    /** Cap of the quiet-speech lift: +18 dB, so a whisper gains, a breath does not pass. */
    private const val MAX_GAIN = 8f

    /** 20 ms of 16 kHz audio: the granularity of the SNR estimate. */
    private const val FRAME = VoiceEngine.SAMPLE_RATE / 50

    @Volatile
    private var denoiser: OfflineSpeechDenoiser? = null

    /** Set once a load attempt has failed; never retried within this process. */
    @Volatile
    private var loadFailed = false

    private fun ensureLoaded(assets: AssetManager) {
        if (denoiser != null || loadFailed) return
        synchronized(this) {
            if (denoiser != null || loadFailed) return
            try {
                val t0 = System.currentTimeMillis()
                denoiser = OfflineSpeechDenoiser(
                    assets,
                    OfflineSpeechDenoiserConfig(
                        OfflineSpeechDenoiserModelConfig(
                            dpdfnet = OfflineSpeechDenoiserDpdfNetModelConfig(
                                // read through the asset manager, like the VAD model:
                                // sherpa validates the path with a plain file check when
                                // the manager is null, and an asset path has no file
                                model = MODEL,
                                attenuationLimitDb = 24f
                            )
                        )
                    )
                )
                Timber.i("Voice denoiser loaded in ${System.currentTimeMillis() - t0} ms")
            } catch (t: Throwable) {
                // every utterance would pay for a doomed retry; fail silent and safe
                loadFailed = true
                Timber.w(t, "Voice denoiser unavailable; running without it")
            }
        }
    }

    /** Also used when the app is idle: the model is small, but it does not have to stay. */
    fun release() {
        synchronized(this) {
            denoiser?.release()
            denoiser = null
        }
    }

    /**
     * The utterance as the recognizer should see it. Returns [samples] unchanged whenever
     * anything is off — a too short utterance, a failed load, a wrong output length.
     */
    fun process(context: Context, samples: FloatArray): FloatArray {
        if (samples.size < FRAME * 5) return samples
        return try {
            val clean = if (estimateSnrDb(samples) < SNR_GATE_DB) {
                denoise(context.applicationContext.assets, samples)
            } else {
                samples
            }
            normalizeQuietness(clean)
        } catch (t: Throwable) {
            Timber.w(t, "Voice conditioning failed; using raw audio")
            samples
        }
    }

    private fun denoise(assets: AssetManager, samples: FloatArray): FloatArray {
        ensureLoaded(assets)
        val d = denoiser ?: return samples
        val out = d.run(samples, VoiceEngine.SAMPLE_RATE)
        if (out.sampleRate != VoiceEngine.SAMPLE_RATE) {
            Timber.w("Voice denoiser returned sample rate ${out.sampleRate}; using raw audio")
            return samples
        }
        // DPDFNet2 trims a few tail samples (model window remainder, 32-128 frames on
        // device): accept any close output and restore the input length by padding with
        // the last denoised sample. Demanding exact equality discarded every result.
        val delta = samples.size - out.samples.size
        if (out.samples.isEmpty() || abs(delta) > samples.size / 4 || abs(delta) > 512) {
            Timber.w("Voice denoiser returned ${out.samples.size}/${samples.size} samples; using raw audio")
            return samples
        }
        if (delta == 0) return out.samples
        val padded = FloatArray(samples.size)
        System.arraycopy(out.samples, 0, padded, 0, out.samples.size)
        val last = out.samples[out.samples.size - 1]
        for (i in out.samples.size until samples.size) padded[i] = last
        return padded
    }

    /**
     * SNR from the frame energy distribution: speech frames sit in the top decile, the
     * noise floor in the lowest quartile. Pure arithmetic, covered by JVM tests.
     */
    @VisibleForTesting
    internal fun estimateSnrDb(samples: FloatArray): Float {
        val frames = samples.size / FRAME
        if (frames < 5) return Float.POSITIVE_INFINITY
        val energies = FloatArray(frames) { i ->
            var sum = 0f
            for (j in i * FRAME until (i + 1) * FRAME) sum += samples[j] * samples[j]
            sqrt(sum / FRAME)
        }
        energies.sort()
        // the lowest quartile's median is the floor; speech lives in the top decile
        val floor = energies[(frames * 0.25f).toInt().coerceIn(0, frames - 1)]
        val speech = energies[(frames * 0.9f).toInt().coerceIn(0, frames - 1)]
        if (floor < 1e-5f) return if (speech > 1e-4f) Float.POSITIVE_INFINITY else 0f
        return 20f * log10(speech / floor)
    }

    /**
     * Lift quiet speech to [TARGET_RMS], never louder than [MAX_GAIN], never into clipping.
     * Returns the input array when there is nothing to change. Pure arithmetic, covered by
     * JVM tests.
     */
    @VisibleForTesting
    internal fun normalizeQuietness(samples: FloatArray): FloatArray {
        if (samples.isEmpty()) return samples
        var sum = 0.0
        var peak = 0f
        for (x in samples) {
            sum += x.toDouble() * x
            val a = abs(x)
            if (a > peak) peak = a
        }
        val rms = sqrt(sum / samples.size).toFloat()
        if (rms < 1e-4f || rms >= TARGET_RMS || peak < 1e-4f) return samples
        var gain = TARGET_RMS / rms
        if (gain > MAX_GAIN) gain = MAX_GAIN
        // soft speech may contain close peaks: never push a sample into clipping
        if (peak * gain > 0.95f) gain = 0.95f / peak
        if (gain <= 1.001f) return samples
        val out = FloatArray(samples.size)
        for (i in samples.indices) out[i] = samples[i] * gain
        return out
    }
}
