/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.filelist

import android.app.Dialog
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Path
import kotlinx.parcelize.Parcelize
import me.zhanghai.android.files.util.ParcelableArgs
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.FolderColorDialogBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.FolderColor
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.FolderColors
import me.zhanghai.android.files.settings.bindFolderColorSwatches
import me.zhanghai.android.files.util.args
import me.zhanghai.android.files.util.putArgs

val FileItem.canSetFolderColor: Boolean
    get() = path.isLinuxPath && attributesNoFollowLinks.isDirectory

class FolderColorDialogFragment : DialogFragment() {
    private val args by args<Args>()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val paths = args.paths
        val binding = FolderColorDialogBinding.inflate(layoutInflater)
        fun bind() {
            val colors = paths.map { FolderColors.get(it) ?: FolderColor.THEME.value }.distinct()
            val selected = colors.singleOrNull()?.let(FolderColor::fromValue)
            bindFolderColorSwatches(binding.swatches, selected, true) { color ->
                FolderColors.set(paths, color.takeUnless { it == FolderColor.THEME }?.value)
                (parentFragment as? FileListFragment)?.clearSelectedFiles()
                dismiss()
            }
        }
        bind()
        FolderColors.changes.observe(this) { bind() }
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.settings_folder_color_title)
            .setView(binding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
    }

    @Parcelize
    class Args(val paths: List<@kotlinx.parcelize.RawValue Path>) : ParcelableArgs

    companion object {
        fun show(files: Collection<FileItem>, fragment: FileListFragment) {
            FolderColorDialogFragment().putArgs(Args(files.map { it.path }))
                .show(fragment.childFragmentManager, "folderColor")
        }
    }
}
