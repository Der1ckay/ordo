/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.editor.image

import android.content.Context
import android.view.LayoutInflater
import android.widget.CheckBox
import android.widget.RadioGroup
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.R

/** Format, size and metadata of a picture copy, preset to the last choice; [action] names the title and the button. */
fun showImageExportDialog(
    context: Context,
    @StringRes action: Int,
    onExport: (ImageExportOptions) -> Unit
): AlertDialog {
    val view = LayoutInflater.from(context).inflate(R.layout.image_export_dialog, null)
    val saved = ImageExportOptionsStore.read()
    val formatGroup = view.findViewById<RadioGroup>(R.id.imageExportFormat)
    val sizeGroup = view.findViewById<RadioGroup>(R.id.imageExportSize)
    val stripMetadata = view.findViewById<CheckBox>(R.id.imageExportStripMetadata)
    formatGroup.check(when (saved.format) {
        null -> R.id.imageExportAuto
        ImageExportFormat.JPEG -> R.id.imageExportJpeg
        ImageExportFormat.PNG -> R.id.imageExportPng
        ImageExportFormat.WEBP -> R.id.imageExportWebp
    })
    sizeGroup.check(when (saved.size) {
        ImageExportSize.ORIGINAL -> R.id.imageExportOriginal
        ImageExportSize.EDGE_4096 -> R.id.imageExport4096
        ImageExportSize.EDGE_2048 -> R.id.imageExport2048
        ImageExportSize.EDGE_1080 -> R.id.imageExport1080
    })
    stripMetadata.isChecked = saved.stripMetadata
    return MaterialAlertDialogBuilder(context)
        .setTitle(action)
        .setView(view)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(action) { _, _ ->
            val options = ImageExportOptions(
                when (formatGroup.checkedRadioButtonId) {
                    R.id.imageExportPng -> ImageExportFormat.PNG
                    R.id.imageExportWebp -> ImageExportFormat.WEBP
                    R.id.imageExportJpeg -> ImageExportFormat.JPEG
                    else -> null
                },
                when (sizeGroup.checkedRadioButtonId) {
                    R.id.imageExport4096 -> ImageExportSize.EDGE_4096
                    R.id.imageExport2048 -> ImageExportSize.EDGE_2048
                    R.id.imageExport1080 -> ImageExportSize.EDGE_1080
                    else -> ImageExportSize.ORIGINAL
                },
                stripMetadata.isChecked
            )
            ImageExportOptionsStore.write(options)
            onExport(options)
        }
        .show()
}
