/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.text

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import me.zhanghai.android.files.R
import me.zhanghai.android.files.util.show

class ConfirmLossySaveDialogFragment : AppCompatDialogFragment() {
    private val listener: Listener
        get() = requireParentFragment() as Listener

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return MaterialAlertDialogBuilder(requireContext(), theme)
            .setMessage(R.string.text_editor_lossy_save_message)
            .setPositiveButton(R.string.keep_editing, null)
            .setNegativeButton(R.string.text_editor_save_anyway) { _, _ -> listener.saveAnyway() }
            .create()
    }

    companion object {
        fun show(fragment: Fragment) {
            ConfirmLossySaveDialogFragment().show(fragment)
        }
    }

    interface Listener {
        fun saveAnyway()
    }
}
