/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.settings

import android.os.Looper
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.NestedScrollView
import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The custom colour dialog on a landscape phone: its scroll area shows the hex field or the pairs below it, not both.
 * A tapped pair must stay in view; the focused field scrolled back up to its cursor (A15 farm, 15.12.2026).
 * Robolectric's text layout does not move the cursor's scroll, so the field giving up the focus is the guard here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w800dp-h360dp-land")
class CustomAccentPairTapTest {
    private fun dialogLike(): Pair<NestedScrollView, EditText> {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles_Material3)
        val activity = controller.setup().get()
        val dp = activity.resources.displayMetrics.density
        val field = EditText(activity).apply { setSingleLine(); setText("#123456") }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(View(activity), LinearLayout.LayoutParams(MATCH_PARENT, (120 * dp).toInt()))
            addView(field, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            // The pairs: twelve rows of 48 dp.
            addView(View(activity), LinearLayout.LayoutParams(MATCH_PARENT, (576 * dp).toInt()))
        }
        val scroll = NestedScrollView(activity).apply { addView(content) }
        activity.setContentView(scroll, android.view.ViewGroup.LayoutParams(MATCH_PARENT, (180 * dp).toInt()))
        shadowOf(Looper.getMainLooper()).idle()
        field.requestFocusFromTouch()
        shadowOf(Looper.getMainLooper()).idle()
        // Scrolled down to the pairs, the field above the top edge.
        scroll.scrollTo(0, (400 * dp).toInt())
        shadowOf(Looper.getMainLooper()).idle()
        return scroll to field
    }

    @Test
    fun aTappedPairStaysInView() {
        val (scroll, field) = dialogLike()
        val before = scroll.scrollY
        putPairHex(field, "#EB0220")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("#EB0220", field.text.toString())
        assertFalse(field.hasFocus())
        assertEquals(before, scroll.scrollY)
    }
}
