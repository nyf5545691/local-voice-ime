/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Local Voice IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class VoiceEnhanceTest {

    private fun rms(samples: FloatArray): Float =
        sqrt(samples.map { it.toDouble() * it }.sum() / samples.size).toFloat()

    private fun peak(samples: FloatArray): Float = samples.maxOf { abs(it) }

    /** Speech bursts over silence: the frames of the pauses make the floor, so SNR is high. */
    private fun cleanSpeech(): FloatArray {
        val rate = VoiceEngine.SAMPLE_RATE
        val out = FloatArray(rate * 3) // 3 s, a third of it speech
        for (i in 0 until rate) {
            out[i] = 0.1f * sin(2.0 * PI * 220 * i / rate).toFloat()
            out[i + 2 * rate] = 0.1f * sin(2.0 * PI * 220 * i / rate).toFloat()
        }
        return out
    }

    /** The same speech buried in hiss: every frame carries energy, so SNR collapses. */
    private fun noisySpeech(): FloatArray {
        val clean = cleanSpeech()
        var seed = 42L
        fun noise(): Float {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            return ((seed shr 33).toFloat() / Int.MAX_VALUE - 1f) * 0.15f
        }
        return FloatArray(clean.size) { clean[it] + noise() }
    }

    @Test
    fun speechOverSilenceEstimatesHighSnr() {
        assertTrue(VoiceEnhance.estimateSnrDb(cleanSpeech()) > 15f)
    }

    @Test
    fun buriedSpeechEstimatesLowSnr() {
        assertTrue(VoiceEnhance.estimateSnrDb(noisySpeech()) < 15f)
    }

    @Test
    fun shortUtterancesSkipTheEstimate() {
        assertEquals(Float.POSITIVE_INFINITY, VoiceEnhance.estimateSnrDb(FloatArray(100)), 0f)
    }

    @Test
    fun normalSpeechIsNotTouched() {
        val speech = cleanSpeech() // 0.1 peak sine, well above the target RMS
        assertSame(speech, VoiceEnhance.normalizeQuietness(speech))
    }

    @Test
    fun quietSpeechIsLiftedToTheTargetLevel() {
        val quiet = FloatArray(VoiceEngine.SAMPLE_RATE) {
            0.008f * sin(2.0 * PI * 220 * it / VoiceEngine.SAMPLE_RATE).toFloat()
        }
        val lifted = VoiceEnhance.normalizeQuietness(quiet)
        assertTrue(rms(lifted) in 0.03f..0.04f)
        assertTrue(peak(lifted) <= 0.95f)
    }

    @Test
    fun theGainNeverPushesAPeakIntoClipping() {
        // quiet on average, but one near-full-scale sample: the lift must not clip it
        var seed = 7L
        fun noise(): Float {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            return ((seed shr 33).toFloat() / Int.MAX_VALUE - 1f) * 0.01f
        }
        val samples = FloatArray(VoiceEngine.SAMPLE_RATE) { noise() }
        samples[samples.size / 2] = 0.93f
        val lifted = VoiceEnhance.normalizeQuietness(samples)
        assertTrue(peak(lifted) <= 0.95f)
    }

    @Test
    fun silenceStaysSilence() {
        val silence = FloatArray(VoiceEngine.SAMPLE_RATE)
        assertSame(silence, VoiceEnhance.normalizeQuietness(silence))
    }
}
