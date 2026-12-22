/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.ui

import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import com.google.android.material.tabs.TabLayout
import me.zhanghai.android.files.R

/**
 * Colours for tabs whose selection is the pill of `music_tab_indicator`: the pill takes Material 3's secondary
 * container (the Material 2 theme has none, so primary at 16 %), the selected label its on-colour, so the label
 * never disappears into a pill of its own colour. Call after the tabs are added: every tab also gets a ripple masked
 * to the pill, because TabLayout's own ripple would flash a square frame around it.
 */
fun TabLayout.applyPillColors() {
    val primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary)
    val pill = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorSecondaryContainer,
        MaterialColors.compositeARGBWithAlpha(primary, 41)
    )
    val selected = MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSecondaryContainer, primary)
    val normal = MaterialColors.getColor(
        this, com.google.android.material.R.attr.colorOnSurfaceVariant,
        MaterialColors.getColor(this, android.R.attr.textColorSecondary)
    )
    val colors = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()), intArrayOf(selected, normal)
    )
    setSelectedTabIndicatorColor(pill)
    tabTextColors = colors
    tabIconTint = colors
    val highlight = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorControlHighlight)
    for (index in 0 until tabCount) {
        getTabAt(index)?.view?.background = RippleDrawable(
            ColorStateList.valueOf(highlight), null, ContextCompat.getDrawable(context, R.drawable.music_tab_indicator)
        )
    }
}
