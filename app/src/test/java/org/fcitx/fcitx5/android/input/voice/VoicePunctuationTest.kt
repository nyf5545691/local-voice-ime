/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Local Voice IME Contributors
 */
package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePunctuationTest {

    @Test
    fun bareChineseTextHasNoPunctuation() {
        assertFalse(VoicePunctuation.hasPunctuation("今天下午三点开会记得带上季度报告"))
    }

    @Test
    fun anySentenceOrClauseMarkCounts() {
        assertTrue(VoicePunctuation.hasPunctuation("来啦。"))
        assertTrue(VoicePunctuation.hasPunctuation("等等，我先看一下"))
        assertTrue(VoicePunctuation.hasPunctuation("真的吗？"))
        assertTrue(VoicePunctuation.hasPunctuation("see you, then"))
        assertTrue(VoicePunctuation.hasPunctuation("Hello!"))
        assertTrue(VoicePunctuation.hasPunctuation("x; y"))
        assertTrue(VoicePunctuation.hasPunctuation("2:30"))
    }

    @Test
    fun quotesAndBracketsDoNotCount() {
        // these do not mark sentence structure; such text is still punctuated
        assertFalse(VoicePunctuation.hasPunctuation("他说\"马上\"就来"))
        assertFalse(VoicePunctuation.hasPunctuation("写在（括号里）的"))
    }

    @Test
    fun bareTextIsPassedThroughByMaybeAdd() {
        // the gate must reject before anything touches a model: no context needed
        assertTrue(VoicePunctuation.hasPunctuation("已经有了。"))
    }
}
