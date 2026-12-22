/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.os.Looper
import android.view.ContextThemeWrapper
import android.widget.CompoundButton
import androidx.appcompat.app.AlertDialog
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** One dialog for editor, batch and viewer share: it starts at the last choice and remembers the new one. */
@RunWith(RobolectricTestRunner::class)
class ImageExportDialogTest {
    // Material 3 is a setting: the dialog must work in both app themes.
    @Test fun presetsTheLastChoiceAndRemembersTheNewOneInMaterial2() = presetsAndRemembers(R.style.Theme_MaterialFiles)

    @Test fun presetsTheLastChoiceAndRemembersTheNewOneInMaterial3() =
        presetsAndRemembers(R.style.Theme_MaterialFiles_Material3)

    private fun presetsAndRemembers(theme: Int) {
        useRobolectricApplication()
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), theme)
        ImageExportOptionsStore.write(ImageExportOptions())
        var chosen: ImageExportOptions? = null

        val first = showImageExportDialog(context, R.string.share) { chosen = it }
        fun AlertDialog.choice(id: Int) = findViewById<CompoundButton>(id)!!
        assertTrue(first.choice(R.id.imageExportAuto).isChecked)
        assertTrue(first.choice(R.id.imageExportOriginal).isChecked)
        assertTrue(first.choice(R.id.imageExportStripMetadata).isChecked)
        first.choice(R.id.imageExportWebp).performClick()
        first.choice(R.id.imageExport1080).performClick()
        first.choice(R.id.imageExportStripMetadata).performClick()
        first.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val expected = ImageExportOptions(ImageExportFormat.WEBP, ImageExportSize.EDGE_1080, stripMetadata = false)
        assertEquals(expected, chosen)
        assertEquals(expected, ImageExportOptionsStore.read())
        val second = showImageExportDialog(context, R.string.image_editor_export_copy) {}
        assertTrue(second.choice(R.id.imageExportWebp).isChecked)
        assertTrue(second.choice(R.id.imageExport1080).isChecked)
        assertFalse(second.choice(R.id.imageExportStripMetadata).isChecked)
        second.dismiss()
    }
}
