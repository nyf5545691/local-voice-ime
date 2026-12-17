/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Local Voice IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.k2fsa.sherpa.onnx.OfflinePunctuation
import com.k2fsa.sherpa.onnx.OfflinePunctuationConfig
import com.k2fsa.sherpa.onnx.OfflinePunctuationModelConfig
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import java.util.concurrent.Executors

/**
 * On-device punctuation for recognized text that has none (CT-Transformer, int8, ~75 MB,
 * downloaded from the settings like the other models).
 *
 * The built-in SenseVoice punctuates by itself, and a refined utterance inherits the fast
 * model's formatting ([VoiceRefine]), so this only fills the gaps: utterances where the
 * recognizer stayed silent on punctuation, and the fine-tuned model, which was trained on
 * unpunctuated dictation. Text that already carries any sentence or clause mark is passed
 * through untouched — re-punctuating a good guess can only make it worse.
 *
 * The vocab is read from the model's metadata, so a single file is the whole model. Inference
 * runs on its own thread and takes roughly 100-300 ms per utterance; any failure returns the
 * input unchanged — punctuation must never eat dictation.
 */
object VoicePunctuation {

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "voice-punct").apply { priority = Thread.NORM_PRIORITY - 1 }
    }.asCoroutineDispatcher()

    @Volatile
    private var punct: OfflinePunctuation? = null

    /** The model only runs when it has been downloaded. */
    fun isActive(context: Context) = VoiceModels.isInstalled(context, VoiceModels.Punct)

    fun release() {
        synchronized(this) {
            punct?.release()
            punct = null
        }
    }

    /** Sentence and clause marks; anything else (quotes, brackets) does not count. */
    @VisibleForTesting
    internal fun hasPunctuation(text: String) = text.any { it in "，。！？、；：,.?!;:…" }

    /**
     * Punctuate [text] when it has no punctuation at all and the model is on the device;
     * any failure returns the input unchanged.
     */
    suspend fun maybeAdd(context: Context, text: String): String {
        if (text.length < 4 || hasPunctuation(text) || !isActive(context)) return text
        return withTimeoutOrNull(4000L) {
            withContext(dispatcher) {
                try {
                    ensureLoaded(context)
                    punct?.addPunctuation(text)?.trim()?.takeIf { it.isNotEmpty() } ?: text
                } catch (t: Throwable) {
                    Timber.w(t, "Voice punctuation failed; keeping recognized text")
                    text
                }
            }
        } ?: text
    }

    private fun ensureLoaded(context: Context) {
        if (punct != null) return
        synchronized(this) {
            if (punct != null) return
            val t0 = System.currentTimeMillis()
            val file = File(VoiceModels.dir(context, VoiceModels.Punct), "model.int8.onnx")
            if (!file.exists()) return
            punct = OfflinePunctuation(
                null,
                OfflinePunctuationConfig(
                    OfflinePunctuationModelConfig(
                        ctTransformer = file.absolutePath,
                        numThreads = 2
                    )
                )
            )
            Timber.i("Voice punctuation loaded in ${System.currentTimeMillis() - t0} ms")
        }
    }
}
