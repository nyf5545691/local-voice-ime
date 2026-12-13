/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2023 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.core

import android.os.Build
import android.view.inputmethod.InputMethodSubtype
import android.view.inputmethod.InputMethodSubtype.InputMethodSubtypeBuilder
import androidx.annotation.RequiresApi
import org.fcitx.fcitx5.android.utils.InputMethodUtil
import org.fcitx.fcitx5.android.utils.appContext
import org.fcitx.fcitx5.android.utils.inputMethodManager

object SubtypeManager {

    private const val MODE_KEYBOARD = "keyboard"

    private const val IM_KEYBOARD = "keyboard-us"

    private val knownSubtypes: HashMap<String, InputMethodSubtype> = hashMapOf()

    /**
     * The only subtype actually registered & enabled in the system, so the
     * Android IME picker shows a single entry (labelled by the first enabled
     * fcitx5 input method, typically Pinyin) instead of one row per input
     * method. Chinese/English switching stays inside the keyboard (fcitx5
     * internal IM switch) and doesn't touch system subtypes.
     */
    var systemSubtype: InputMethodSubtype? = null
        private set

    fun subtypeOf(inputMethod: String): InputMethodSubtype? {
        return knownSubtypes[inputMethod]
    }

    fun inputMethodOf(subtype: InputMethodSubtype): String {
        return subtype.extraValue.ifEmpty { IM_KEYBOARD }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun syncWith(inputMethods: Array<InputMethodEntry>) {
        knownSubtypes.clear()
        inputMethods.forEach { im ->
            knownSubtypes[im.uniqueName] = InputMethodSubtypeBuilder()
                .setSubtypeId(im.uniqueName.hashCode())
                .setSubtypeExtraValue(im.uniqueName)
                .setSubtypeNameOverride(im.displayName)
                .setSubtypeMode(MODE_KEYBOARD)
                .setIsAsciiCapable(im.uniqueName == IM_KEYBOARD)
                .build()
        }
        val visible = inputMethods.firstOrNull()
        systemSubtype = visible?.let { knownSubtypes[it.uniqueName] }
        val imm = appContext.inputMethodManager
        val imiId = InputMethodUtil.componentName
        val exposed = systemSubtype?.let { arrayOf(it) } ?: arrayOf<InputMethodSubtype>()
        val hashCodes = systemSubtype?.let { intArrayOf(it.hashCode()) } ?: intArrayOf()
        // although this method has been marked as deprecated,
        // dynamic subtypes have to be "registered" before they can be "enabled"
        @Suppress("DEPRECATION")
        imm.setAdditionalInputMethodSubtypes(imiId, exposed)
        imm.setExplicitlyEnabledInputMethodSubtypes(imiId, hashCodes)
    }
}
