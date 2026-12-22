/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.annotation.SuppressLint
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.menu.MenuBuilder
import me.zhanghai.android.files.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The selection More menu on a landscape phone (A15: about 360 dp tall) has more entries than fit above the bar. It
 * must stop at the bar and scroll, not slide over it (farm 15.12.2026: menu bottom 978, bar top 858).
 */
@RunWith(RobolectricTestRunner::class)
class SelectionMorePopupPlacementTest {
    @SuppressLint("RestrictedApi")
    private fun popupBottomAndBarTop(theme: Int, entries: Int): Pair<Int, Int> {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(theme)
        val activity = controller.setup().get()
        val dp = activity.resources.displayMetrics.density
        val bar = FrameLayout(activity)
        val button = Button(activity)
        bar.addView(button, FrameLayout.LayoutParams((96 * dp).toInt(), MATCH_PARENT, Gravity.END))
        activity.setContentView(FrameLayout(activity).apply {
            addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, (72 * dp).toInt(), Gravity.BOTTOM))
        })
        shadowOf(Looper.getMainLooper()).idle()
        val menu = MenuBuilder(activity)
        for (i in 1..entries) menu.add(0, i, i, "Entry $i")
        val helper = SelectionMorePopup.show(menu, bar, button)
        shadowOf(Looper.getMainLooper()).idle()
        val popup = helper.listView!!.rootView.layoutParams as WindowManager.LayoutParams
        val barInWindow = IntArray(2).also { bar.getLocationInWindow(it) }
        helper.dismiss()
        return popup.y + popup.height to barInWindow[1]
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun aTallMenuOnALandscapePhoneEndsAtTheBar() {
        for (theme in listOf(R.style.Theme_MaterialFiles, R.style.Theme_MaterialFiles_Material3)) {
            val (popupBottom, barTop) = popupBottomAndBarTop(theme, 10)
            assertTrue("popup bottom $popupBottom, bar top $barTop", popupBottom <= barTop)
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun aShortMenuSitsRightAboveTheBar() {
        val (popupBottom, barTop) = popupBottomAndBarTop(R.style.Theme_MaterialFiles_Material3, 2)
        assertTrue("popup bottom $popupBottom, bar top $barTop", popupBottom in barTop - 8..barTop)
    }
}
