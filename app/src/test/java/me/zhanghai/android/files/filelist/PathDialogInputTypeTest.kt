/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.os.Looper
import android.text.InputType
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class PathDialogInputTypeTest {
    @Before fun setUp() = useRobolectricApplication()

    // A path is no word: the keyboard must not capitalise or autocorrect it (Tab S9 Ultra: "ordoe2e" -> "OrdoE2E").
    @Test fun theGoToFieldTakesAPathNotAWord() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java)
            .also { it.get().setTheme(R.style.Theme_MaterialFiles) }.setup().get()
        val host = Host()
        activity.supportFragmentManager.beginTransaction().add(android.R.id.content, host, "host").commitNow()
        NavigateToPathDialogFragment.show(Paths.get("/storage/emulated/0"), host)
        shadowOf(Looper.getMainLooper()).idle()
        val edit = (ShadowDialog.getLatestDialog() as AlertDialog).findViewById<EditText>(R.id.nameEdit)!!
        assertEquals(InputType.TYPE_TEXT_VARIATION_URI, edit.inputType and InputType.TYPE_MASK_VARIATION)
        assertNotEquals(0, edit.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertEquals(0, edit.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
    }

    class Host : Fragment(), NavigateToPathDialogFragment.Listener {
        override fun navigateTo(path: Path) = Unit
    }
}
