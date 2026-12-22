/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filejob.RecipeBatchTarget

fun Fragment.showRecipePasteDialog(
    targets: List<RecipeBatchTarget>,
    recipe: EditRecipe,
    showExportChoice: Boolean,
    onStarted: () -> Unit = {}
) {
    val context = requireContext()
    val choices = if (showExportChoice) {
        arrayOf(
            getString(R.string.image_recipe_include_crop_rotation),
            getString(R.string.image_recipe_export_copies)
        )
    } else {
        arrayOf(getString(R.string.image_recipe_include_crop_rotation))
    }
    val checked = BooleanArray(choices.size)
    MaterialAlertDialogBuilder(context)
        .setTitle(R.string.image_recipe_paste_dialog_title)
        .setMultiChoiceItems(choices, checked) { _, which, isChecked -> checked[which] = isChecked }
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.image_recipe_paste) { _, _ ->
            val exportCopies = checked.getOrElse(1) { false }
            val start = { options: ImageExportOptions ->
                FileJobService.pasteImageRecipe(
                    targets, recipe, checked[0], exportCopies, context, options
                )
                onStarted()
            }
            if (exportCopies) showImageExportDialog(context, R.string.image_editor_export_copy, start) else start(ImageExportOptions())
        }
        .show()
}
