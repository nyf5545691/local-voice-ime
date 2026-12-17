/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Local Voice IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import timber.log.Timber
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.concurrent.Executors
import kotlin.math.exp

/**
 * On-device whole-sentence homophone correction with MacBERT4CSC (int8 ONNX, ~100 MB,
 * downloaded from the settings). Where [TextCorrector] rewrites pre-listed wrong
 * spellings, this model reads the whole utterance and rewrites whichever characters
 * the context says are wrong — the same class of fix the big input methods do,
 * except that it never leaves the phone.
 *
 * The model alone over-corrects (it confidently swaps one wrong character for
 * another, e.g. 在次→再此, or 他的→她), so every proposed change passes a
 * dictionary gate, measured against a word list of ~109k two-character words:
 * a rewrite is kept only where the ORIGINAL pair is not a word and the
 * CORRECTED pair is one. Everything else stays as recognized.
 *
 * Inference runs on its own single thread; a call adds roughly 100-300 ms to an
 * utterance, so it is gated behind the downloaded model and a switch.
 */
object MacBertCorrector {

    /** The model only rewrites CJK ideographs; keep everything else as recognized. */
    private fun isCjk(c: Char) =
        c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF'

    private const val MAX_TOKENS = 120  // inside BERT's 512 window, incl. CLS/SEP

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "voice-macbert").apply { priority = Thread.NORM_PRIORITY - 1 }
    }.asCoroutineDispatcher()

    @Volatile
    private var session: OrtSession? = null

    @Volatile
    private var vocab: Map<String, Int>? = null

    /** Two-character words the dictionary gate trusts. */
    @Volatile
    private var words: Set<String>? = null

    @Volatile
    private var loadedDir: String? = null

    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    /**
     * Set when the ORT Java bindings cannot load at all (e.g. the native library on
     * device does not export what libonnxruntime4j_jni.so imports). Every utterance
     * would otherwise pay a doomed dlopen retry; fail fast and safe until the
     * process restarts.
     */
    @Volatile
    private var bindingsBroken = false

    /** The model only runs when it was downloaded and the user kept it enabled. */
    fun isActive(context: Context) =
        AppPrefs.getInstance().voiceInput.voiceAiCorrect.getValue() &&
            VoiceModels.isInstalled(context, VoiceModels.MacBert)

    fun release() {
        synchronized(this) {
            session?.close()
            session = null
            vocab = null
            words = null
            loadedDir = null
        }
    }

    /**
     * Correct [text] when the model is on the device and enabled; any failure
     * returns the input unchanged — a broken corrector must never eat dictation.
     */
    suspend fun maybeCorrect(context: Context, text: String): String {
        if (text.length < 2 || !isActive(context)) return text
        // a slow first load must not hold the utterance: better plain than late
        return withTimeoutOrNull(3000L) {
            withContext(dispatcher) { correctBlocking(context, text) }
        } ?: text
    }

    /** Synchronous variant for callers that already sit on their own worker thread. */
    fun correctBlocking(context: Context, text: String): String {
        if (text.length < 2 || !isActive(context)) return text
        if (bindingsBroken) return text
        return try {
            val dir = VoiceModels.dir(context, VoiceModels.MacBert)
            ensureLoaded(dir, context)
            val s = session ?: return text
            val v = vocab ?: return text
            val dict = words ?: return text
            val out = StringBuilder(text.length)
            for (chunk in chunk(text)) {
                out.append(correctChunk(s, v, dict, chunk) ?: chunk)
            }
            out.toString()
        } catch (t: Throwable) {
            // a broken native binding never heals mid-process; stop paying for it
            if (t is UnsatisfiedLinkError || t is NoClassDefFoundError) bindingsBroken = true
            Timber.w(t, "MacBERT correction failed; keeping recognized text")
            text
        }
    }

    private fun ensureLoaded(dir: File, context: Context) {
        if (session != null && loadedDir == dir.absolutePath) return
        synchronized(this) {
            if (session != null && loadedDir == dir.absolutePath) return
            session?.close()
            session = null
            val modelFile = File(dir, "model_int8.onnx")
            val vocabFile = File(dir, "vocab.txt")
            if (!modelFile.exists() || !vocabFile.exists()) return
            val t0 = System.currentTimeMillis()
            val map = HashMap<String, Int>(22000)
            vocabFile.readLines().forEachIndexed { i, line ->
                val token = line.trimEnd('\n', '\r')
                if (token.isNotEmpty() && !map.containsKey(token)) map[token] = i
            }
            // the gate dictionary ships in the APK next to the replacer files
            val dict = HashSet<String>(120000)
            runCatching {
                context.assets.open("voice/hr/correction-dict.txt").bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val w = line.trim()
                        if (w.length == 2) dict.add(w)
                    }
                }
            }
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setInterOpNumThreads(1)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            session = env.createSession(modelFile.absolutePath, opts)
            vocab = map
            words = dict
            loadedDir = dir.absolutePath
            Timber.i("MacBERT loaded in ${System.currentTimeMillis() - t0} ms, vocab=${map.size} words=${dict.size}")
        }
    }

    /** Split on sentence marks so no BERT window is cut mid-sentence; hard-split as a last resort. */
    @VisibleForTesting
    internal fun chunk(text: String): List<String> {
        if (text.length <= MAX_TOKENS) return listOf(text)
        val out = mutableListOf<String>()
        var start = 0
        val breaks = "。！？；，,.!?; "
        var i = 0
        while (i < text.length) {
            if (text[i] in breaks && i - start >= MAX_TOKENS / 2) {
                out.add(text.substring(start, i + 1))
                start = i + 1
            }
            i++
        }
        if (start < text.length) out.add(text.substring(start))
        return out
    }

    /** Returns null when nothing was changed. */
    private fun correctChunk(s: OrtSession, v: Map<String, Int>, dict: Set<String>, text: String): String? {
        val cls = v["[CLS]"] ?: return null
        val sep = v["[SEP]"] ?: return null
        val unk = v["[UNK]"] ?: -1
        val tokens = tokenize(text, v)
        if (tokens.isEmpty() || tokens.size > MAX_TOKENS) return null
        val seq = tokens.size + 2
        val ids = LongArray(seq)
        val mask = LongArray(seq)
        val types = LongArray(seq)
        ids[0] = cls.toLong(); mask[0] = 1
        tokens.forEachIndexed { i, t ->
            ids[i + 1] = (v[t] ?: unk).toLong()
            mask[i + 1] = 1
        }
        ids[seq - 1] = sep.toLong(); mask[seq - 1] = 1
        val shape = longArrayOf(1, seq.toLong())
        OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape).use { inputIds ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(mask), shape).use { attentionMask ->
                OnnxTensor.createTensor(env, LongBuffer.wrap(types), shape).use { tokenTypes ->
                    s.run(
                        mapOf(
                            "input_ids" to inputIds,
                            "attention_mask" to attentionMask,
                            "token_type_ids" to tokenTypes
                        )
                    ).use { results ->
                        val logits = (results[0] as OnnxTensor).floatBuffer
                        return decode(logits, seq, v, dict, tokens)
                    }
                }
            }
        }
    }

    /** BERT-Chinese preprocessing: CJK chars stand alone, other runs go through WordPiece. */
    @VisibleForTesting
    internal fun tokenize(text: String, v: Map<String, Int>): List<String> {
        val spaced = StringBuilder()
        for (c in text) {
            if (isCjk(c) && spaced.isNotEmpty() && !isCjk(spaced.last())) spaced.append(' ')
            if (!isCjk(c) && spaced.isNotEmpty() && isCjk(spaced.last())) spaced.append(' ')
            spaced.append(c)
        }
        val out = mutableListOf<String>()
        outer@ for (raw in spaced.toString().split(" ")) {
            if (raw.isEmpty()) continue
            if (raw.length == 1) {
                out.add(raw)
                continue
            }
            if (raw.all { isCjk(it) }) {
                out.addAll(raw.map { it.toString() })
                continue
            }
            // WordPiece for non-CJK runs; give up on runs the vocab cannot cover
            var start = 0
            while (start < raw.length) {
                var end = raw.length
                var found = -1
                while (start < end) {
                    val sub = (if (start > 0) "##" else "") + raw.substring(start, end)
                    if (v.containsKey(sub)) {
                        found = end
                        out.add(sub)
                        break
                    }
                    end--
                }
                if (found == -1) {
                    out.add(raw)
                    continue@outer
                }
                start = found
            }
        }
        return out
    }

    /**
     * Group consecutive single-CJK tokens into segments, propose the model's
     * rewrite per segment, and keep it only when a corrected window is a word
     * while the original one is not.
     */
    private fun decode(
        logits: FloatBuffer,
        seq: Int,
        v: Map<String, Int>,
        dict: Set<String>,
        tokens: List<String>
    ): String? {
        val vocabSize = logits.remaining() / seq
        val idToToken = v.entries.associate { (k, i) -> i to k }
        val preds = arrayOfNulls<String>(tokens.size)
        for (j in tokens.indices) {
            val base = (j + 1) * vocabSize
            var best = 0
            var bestLogit = Float.NEGATIVE_INFINITY
            for (i in 0 until vocabSize) {
                val l = logits.get(base + i)
                if (l > bestLogit) {
                    bestLogit = l
                    best = i
                }
            }
            preds[j] = idToToken[best]
        }
        var changed = false
        val sb = StringBuilder(tokens.size)
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.length != 1 || !isCjk(t[0])) {
                sb.append(t); i++; continue
            }
            var j = i
            while (j < tokens.size && tokens[j].length == 1 && isCjk(tokens[j][0])) j++
            val seg = tokens.subList(i, j)
            val segPred = preds.copyOfRange(i, j)
            if (segPred.contentEquals(seg.toTypedArray())) {
                sb.append(seg.joinToString(""))
            } else {
                var accept = false
                for (k in 0 until seg.size - 1) {
                    val original = "${seg[k]}${seg[k + 1]}"
                    val proposed = "${segPred[k]}${segPred[k + 1]}"
                    if (proposed in dict && original !in dict) {
                        accept = true
                        break
                    }
                }
                if (accept) {
                    sb.append(segPred.joinToString(""))
                    changed = true
                } else {
                    sb.append(seg.joinToString(""))
                }
            }
            i = j
        }
        return if (changed) sb.toString() else null
    }
}
