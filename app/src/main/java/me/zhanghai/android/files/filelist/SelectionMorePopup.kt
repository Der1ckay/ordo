/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.annotation.SuppressLint
import android.view.Gravity
import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.view.menu.MenuPopupHelper
import me.zhanghai.android.files.R

/**
 * Placement of the selection "More" menu: above the bar, on the More button's side, never over the bar.
 *
 * [showX] is the x passed to [androidx.appcompat.view.menu.MenuPopupHelper.show]: with Gravity.END
 * that is the top-end corner on the bar; the helper then subtracts the bar width in LTR.
 */
internal object SelectionMorePopup {
    fun showX(barLeft: Int, buttonLeft: Int, buttonRight: Int, rtl: Boolean): Int =
        if (rtl) buttonLeft - barLeft else buttonRight - barLeft

    fun maxHeight(windowTop: Int, barTop: Int): Int = (barTop - windowTop).coerceAtLeast(0)

    fun sitsAboveBar(popupBottom: Int, barTop: Int): Boolean = popupBottom <= barTop

    /** Shows [menu] anchored to [bar], on the side of the More [button], growing upwards from the bar. */
    @SuppressLint("RestrictedApi")
    fun show(menu: MenuBuilder, bar: View, button: View): MenuPopupHelper {
        val context = ContextThemeWrapper(bar.context, R.style.ThemeOverlay_Ordo_SelectionMorePopup)
        val helper = MenuPopupHelper(context, menu, bar, true, androidx.appcompat.R.attr.popupMenuStyle)
        helper.gravity = Gravity.END
        helper.setForceShowIcon(true)
        val barOnScreen = IntArray(2)
        val buttonOnScreen = IntArray(2)
        bar.getLocationOnScreen(barOnScreen)
        button.getLocationOnScreen(buttonOnScreen)
        // popupMenuStyle has overlapAnchor false, so y = 0 flips the menu above the bar instead of over it.
        helper.show(
            showX(
                barOnScreen[0], buttonOnScreen[0], buttonOnScreen[0] + button.width,
                bar.layoutDirection == View.LAYOUT_DIRECTION_RTL
            ),
            0
        )
        // Last item ("Select all") stays at the bar when the list is taller than the space above it.
        helper.listView?.isStackFromBottom = true
        return helper
    }
}
