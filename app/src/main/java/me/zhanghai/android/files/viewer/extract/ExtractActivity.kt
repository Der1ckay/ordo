/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.extract

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.provider.archive.createArchiveRootPath
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.showToast

/**
 * "Extract" in the chooser when another app opens an archive. A content URI is copied into the
 * app cache while this activity still holds the read grant; the extract job then reads the copy.
 * A file URI is used directly only when its canonical path is shared storage.
 */
class ExtractActivity : AppActivity() {
    private val viewModel by viewModels<ExtractViewModel>()
    private val openDirectoryLauncher =
        registerForActivityResult(OpenExtractDirectoryContract(), ::onOpenDirectoryResult)
    private var copyDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel.phase.observe(this) { onPhase(it) }
        if (viewModel.phase.value !is ExtractViewModel.Phase.Idle) return
        val savedArchive = savedInstanceState?.getString(STATE_ARCHIVE)
        if (savedArchive != null) {
            viewModel.restore(
                savedArchive,
                savedInstanceState.getString(STATE_CACHE),
                savedInstanceState.getString(STATE_NAME),
                savedInstanceState.getBoolean(STATE_PICKER),
                savedInstanceState.getLong(STATE_BYTES, -1L)
            )
        } else {
            viewModel.start(applicationContext, intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewModel.archivePath?.let { outState.putString(STATE_ARCHIVE, it.toString()) }
        viewModel.cachePath()?.let { outState.putString(STATE_CACHE, it) }
        outState.putString(STATE_NAME, viewModel.displayName)
        outState.putBoolean(STATE_PICKER, viewModel.pickerLaunched)
        outState.putLong(STATE_BYTES, viewModel.completedBytes)
    }

    override fun onDestroy() {
        dismissCopy()
        super.onDestroy()
    }

    private fun onPhase(phase: ExtractViewModel.Phase) {
        when (phase) {
            is ExtractViewModel.Phase.Copying -> if (!isFinishing) showCopying(phase)
            is ExtractViewModel.Phase.Pick -> {
                dismissCopy()
                if (!viewModel.pickerLaunched && !isFinishing) {
                    viewModel.markPickerLaunched()
                    openDirectoryLauncher.launch(downloads() to phase.name)
                }
            }
            is ExtractViewModel.Phase.Ready -> if (!isFinishing) extract(phase.directory)
            is ExtractViewModel.Phase.Failed -> {
                dismissCopy()
                if (!isFinishing) {
                    showToast(
                        if (phase.noSpace) R.string.extract_open_with_no_space
                        else R.string.extract_open_with_error
                    )
                    finish()
                }
            }
            ExtractViewModel.Phase.Cancelled -> {
                dismissCopy()
                if (!isFinishing) finish()
            }
            ExtractViewModel.Phase.Idle, ExtractViewModel.Phase.Checking -> Unit
        }
    }

    private fun showCopying(phase: ExtractViewModel.Phase.Copying) {
        val dialog = copyDialog ?: MaterialAlertDialogBuilder(this)
            .setTitle(R.string.extract_open_with_copying)
            .setMessage(phase.name)
            .setView(R.layout.extract_copy_dialog)
            .setNegativeButton(android.R.string.cancel) { _, _ -> viewModel.cancel() }
            .create()
            .also { created ->
                created.setCanceledOnTouchOutside(false)
                created.setOnCancelListener { viewModel.cancel() }
                created.show()
                created.getButton(AlertDialog.BUTTON_NEGATIVE)?.let { button ->
                    val size = (48 * resources.displayMetrics.density).toInt()
                    button.minimumWidth = size
                    button.minimumHeight = size
                    button.minWidth = size
                    button.minHeight = size
                }
                copyDialog = created
            }
        dialog.setMessage(phase.name)
        val bar = dialog.findViewById<LinearProgressIndicator>(R.id.progress) ?: return
        val total = phase.total
        if (total != null && total > 0L) {
            bar.isIndeterminate = false
            bar.max = 1000
            bar.setProgressCompat(((phase.copied * 1000) / total).toInt().coerceIn(0, 1000), true)
        } else if (!bar.isIndeterminate) {
            bar.isIndeterminate = true
        }
    }

    private fun dismissCopy() {
        val dialog = copyDialog ?: return
        copyDialog = null
        dialog.setOnCancelListener(null)
        dialog.dismiss()
    }

    private fun onOpenDirectoryResult(result: Path?) {
        viewModel.selectDirectory(result)
    }

    private fun extract(directory: Path) {
        val archive = viewModel.archivePath ?: return
        val cache = viewModel.handOff()
        try {
            FileJobService.copy(
                listOf(archive.createArchiveRootPath()), directory, this,
                cache?.let { file -> { ExtractCopies.dropAsync(file) } }
            )
        } catch (e: RuntimeException) {
            cache?.let { ExtractCopies.dropAsync(it) }
            showToast(R.string.extract_open_with_error)
            finish()
            return
        }
        startActivity(
            FileListActivity.createViewIntent(directory).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    private fun downloads(): Path =
        Paths.get(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path)

    private class OpenExtractDirectoryContract : ActivityResultContract<Pair<Path, String>, Path?>() {
        override fun createIntent(context: Context, input: Pair<Path, String>): Intent =
            FileListActivity.own(FileListActivity::class.createIntent())
                .setAction(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .apply {
                    extraPath = input.first
                    putExtra(Intent.EXTRA_TITLE, input.second)
                }

        override fun parseResult(resultCode: Int, intent: Intent?): Path? =
            if (resultCode == Activity.RESULT_OK) intent?.extraPath else null
    }

    companion object {
        private const val STATE_ARCHIVE = "extract_archive"
        private const val STATE_CACHE = "extract_cache"
        private const val STATE_NAME = "extract_name"
        private const val STATE_PICKER = "extract_picker"
        private const val STATE_BYTES = "extract_bytes"
    }
}
