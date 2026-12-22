/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.video.background

import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.BooleanSettingLiveData
import me.zhanghai.android.files.settings.SettingLiveData
import me.zhanghai.android.files.settings.StringSettingLiveData

/** Ordo Video's "Keep playing in the background" and "Picture-in-picture" (settings_video.xml, group Playback). */
object VideoBackgroundPrefs {
    const val BACKGROUND_OFF = "off"
    const val BACKGROUND_AUDIO = "audio"

    val BACKGROUND: SettingLiveData<String> =
        StringSettingLiveData(R.string.pref_key_video_background, R.string.pref_default_value_video_background)
    val PIP: SettingLiveData<Boolean> =
        BooleanSettingLiveData(R.string.pref_key_video_pip, R.bool.pref_default_value_true)
    /** "Keep playing in a small window on Back": Back in the player enters picture-in-picture (off by default). */
    val BACK_PIP: SettingLiveData<Boolean> =
        BooleanSettingLiveData(R.string.pref_key_video_back_pip, R.bool.pref_default_value_false)
}

/** When the video keeps going without its screen, and the picture-in-picture window's shape. Unit-tested. */
object VideoBackgroundRules {
    // Android's limits for a picture-in-picture aspect ratio (PictureInPictureParams.Builder.setAspectRatio).
    private const val MAX_RATIO = 2.39f
    private const val MIN_RATIO = 1f / MAX_RATIO

    /**
     * On leaving the screen: only "Sound only" keeps a playing video going. Closing it, or closing its
     * picture-in-picture window, always ends it; the screen going off while the window shows does not. A Tresor
     * video never outlives its screen.
     */
    fun keepsPlaying(
        setting: String, playing: Boolean, wasInPip: Boolean, inPip: Boolean, finishing: Boolean,
        vault: Boolean = false
    ): Boolean = !vault && setting == VideoBackgroundPrefs.BACKGROUND_AUDIO && playing &&
        !dismissedPip(wasInPip, inPip) && !finishing

    /** Home while playing goes to picture-in-picture when the device can and the setting is on. */
    fun entersPip(enabled: Boolean, supported: Boolean, playing: Boolean): Boolean = enabled && supported && playing

    /** A window that was in picture-in-picture and is no longer there was dismissed. */
    fun dismissedPip(wasInPip: Boolean, inPip: Boolean): Boolean = wasInPip && !inPip

    /** Why picture-in-picture cannot be used on this device, for the "on Back" switch. */
    enum class PipAvailability { AVAILABLE, UNSUPPORTED, DISABLED_FOR_APP }

    fun pipAvailability(sdk: Int, hasFeature: Boolean, allowedForApp: Boolean): PipAvailability = when {
        sdk < 26 || !hasFeature -> PipAvailability.UNSUPPORTED
        !allowedForApp -> PipAvailability.DISABLED_FOR_APP
        else -> PipAvailability.AVAILABLE
    }

    /**
     * Back (after every other Back consumer passed) goes to picture-in-picture instead of closing, only while the
     * video plays, the switch is on, the device and the user allow it and the screen is not in multi-window mode.
     */
    fun backEntersPip(
        enabled: Boolean, availability: PipAvailability, playing: Boolean, multiWindow: Boolean
    ): Boolean = enabled && availability == PipAvailability.AVAILABLE && playing && !multiWindow

    /**
     * Width and height of the window's aspect ratio, from the video's size and pixel shape, clamped to what Android
     * accepts; null while the size is unknown.
     */
    fun pipAspect(width: Int, height: Int, pixelRatio: Float): Pair<Int, Int>? {
        if (width <= 0 || height <= 0) return null
        val shown = Math.round(width * (pixelRatio.takeIf { it > 0f && it.isFinite() } ?: 1f)).coerceAtLeast(1)
        val ratio = shown.toFloat() / height
        return when {
            ratio > MAX_RATIO -> 239 to 100
            ratio < MIN_RATIO -> 100 to 239
            else -> shown to height
        }
    }
}
