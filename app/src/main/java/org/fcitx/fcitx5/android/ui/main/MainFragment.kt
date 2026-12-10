/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.common.PaddingPreferenceFragment
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.Const
import org.fcitx.fcitx5.android.utils.addCategory
import org.fcitx.fcitx5.android.utils.addPreference
import org.fcitx.fcitx5.android.utils.item
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class MainFragment : PaddingPreferenceFragment() {

    private val expertMode get() = AppPrefs.getInstance().internal.expertMode

    override fun onViewCreated(
        view: View, savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)
        // AboutMenuProvider is tied to viewLifecycleOwner, so the about menu items
        // are automatically shown when this Fragment is visible and removed when it's not
        requireActivity().addMenuProvider(
            AboutMenuProvider(), viewLifecycleOwner, Lifecycle.State.STARTED
        )
    }

    private inner class AboutMenuProvider : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
            menu.item(R.string.faq) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Const.faqUrl)))
            }
            menu.item(R.string.developer) {
                navigateWithAnim(SettingsRoute.Developer)
            }
            menu.item(R.string.about) {
                navigateWithAnim(SettingsRoute.About)
            }
        }

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean = false
    }

    private fun PreferenceCategory.addDestinationPreference(
        @StringRes title: Int,
        @DrawableRes icon: Int,
        route: SettingsRoute
    ) {
        addPreference(title, icon = icon) {
            navigateWithAnim(route)
        }
    }

    /** The entries a regular user needs; everything else is behind expert mode. */
    private fun PreferenceCategory.addCommonDestinations() {
        addDestinationPreference(
            R.string.voice_input,
            R.drawable.ic_baseline_keyboard_voice_24,
            SettingsRoute.VoiceInput
        )
        addDestinationPreference(
            R.string.theme,
            R.drawable.ic_baseline_palette_24,
            SettingsRoute.Theme
        )
        addDestinationPreference(
            R.string.virtual_keyboard,
            R.drawable.ic_baseline_keyboard_24,
            SettingsRoute.VirtualKeyboard
        )
        addDestinationPreference(
            R.string.input_methods,
            R.drawable.ic_baseline_language_24,
            SettingsRoute.InputMethodList
        )
        addDestinationPreference(
            R.string.clipboard,
            R.drawable.ic_clipboard,
            SettingsRoute.Clipboard
        )
        addDestinationPreference(
            R.string.app_update,
            R.drawable.ic_baseline_sync_24,
            SettingsRoute.AppUpdate
        )
    }

    private fun PreferenceScreen.addExpertSwitch() {
        addCategory("Expert") {
            SwitchPreferenceCompat(requireContext()).apply {
                key = expertMode.key
                setTitle(R.string.expert_mode)
                setSummary(R.string.expert_mode_summary)
                isIconSpaceReserved = false
                isPersistent = true
                isChecked = expertMode.getValue()
                setOnPreferenceChangeListener { _, newValue ->
                    view?.post { preferenceScreen = buildScreen() }
                    true
                }
            }.also { addPreference(it) }
        }
    }

    private fun buildScreen(): PreferenceScreen =
        preferenceManager.createPreferenceScreen(requireContext()).apply {
            if (expertMode.getValue()) {
                addCategory("Fcitx") {
                    addDestinationPreference(
                        R.string.global_options,
                        R.drawable.ic_baseline_tune_24,
                        SettingsRoute.GlobalConfig
                    )
                    addDestinationPreference(
                        R.string.input_methods,
                        R.drawable.ic_baseline_language_24,
                        SettingsRoute.InputMethodList
                    )
                    addDestinationPreference(
                        R.string.addons,
                        R.drawable.ic_baseline_extension_24,
                        SettingsRoute.AddonList
                    )
                }
                addCategory("Android") {
                    addDestinationPreference(
                        R.string.theme,
                        R.drawable.ic_baseline_palette_24,
                        SettingsRoute.Theme
                    )
                    addDestinationPreference(
                        R.string.voice_input,
                        R.drawable.ic_baseline_keyboard_voice_24,
                        SettingsRoute.VoiceInput
                    )
                    addDestinationPreference(
                        R.string.virtual_keyboard,
                        R.drawable.ic_baseline_keyboard_24,
                        SettingsRoute.VirtualKeyboard
                    )
                    addDestinationPreference(
                        R.string.candidates_window,
                        R.drawable.ic_baseline_list_alt_24,
                        SettingsRoute.CandidatesWindow
                    )
                    addDestinationPreference(
                        R.string.clipboard,
                        R.drawable.ic_clipboard,
                        SettingsRoute.Clipboard
                    )
                    addDestinationPreference(
                        R.string.emoji_and_symbols,
                        R.drawable.ic_baseline_emoji_symbols_24,
                        SettingsRoute.Symbol
                    )
                    addDestinationPreference(
                        R.string.plugins,
                        R.drawable.ic_baseline_android_24,
                        SettingsRoute.Plugin
                    )
                    addDestinationPreference(
                        R.string.advanced,
                        R.drawable.ic_baseline_more_horiz_24,
                        SettingsRoute.Advanced
                    )
                    addDestinationPreference(
                        R.string.app_update,
                        R.drawable.ic_baseline_sync_24,
                        SettingsRoute.AppUpdate
                    )
                }
            } else {
                addCategory("Common") {
                    isIconSpaceReserved = false
                    addCommonDestinations()
                }
            }
            addExpertSwitch()
        }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceScreen = buildScreen()
    }
}