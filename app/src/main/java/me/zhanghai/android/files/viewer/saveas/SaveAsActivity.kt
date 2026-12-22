/*
 * Copyright (c) 2024 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.viewer.saveas

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.lifecycle.lifecycleScope
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.appPrivateUriRejected
import me.zhanghai.android.files.file.asMimeTypeOrNull
import me.zhanghai.android.files.file.isAppPrivatePath
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.util.getParcelableExtraSafe
import me.zhanghai.android.files.util.saveAsPath
import me.zhanghai.android.files.util.showToast

class SaveAsActivity : AppActivity() {
    private val createFileLauncher =
        registerForActivityResult(FileListActivity.CreateFileContract(), ::onCreateFileResult)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val intent = intent
        val mimeType = intent.type?.asMimeTypeOrNull() ?: MimeType.ANY
        val path = intent.saveAsPath
        if (path == null) {
            showToast(R.string.save_as_error)
            finish()
            return
        }
        // The picker's result reaches the recreated activity (rotation); a second picker must not open.
        if (savedInstanceState != null) return
        lifecycleScope.launch {
            if (sourceRejected()) {
                showToast(R.string.save_as_error)
                finish()
                return@launch
            }
            val title = path.fileName.toString()
            val initialPath =
                Paths.get(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).path
                )
            createFileLauncher.launch(Triple(mimeType, title, initialPath))
        }
    }

    // This activity is only ever started by other apps, so its source is never trusted as Ordo's own.
    private suspend fun sourceRejected(): Boolean {
        val path = intent.saveAsPath ?: return true
        val uris = listOfNotNull(
            intent.dataString, intent.getParcelableExtraSafe<Uri>(Intent.EXTRA_STREAM)?.toString()
        )
        // The system checks the grant for the data URI and the ClipData items only; a stream extra outside them was
        // never checked, so every source must be one of those.
        val clip = intent.clipData
        val checked = listOfNotNull(intent.dataString) +
            (0 until (clip?.itemCount ?: 0)).mapNotNull { clip!!.getItemAt(it).uri?.toString() }
        if (!saveAsSourceAccepted(uris, intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0, checked)) {
            return true
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                uris.any { appPrivateUriRejected(it, allowOwnShare = true) } || isAppPrivatePath(path)
            }.getOrDefault(true)
        }
    }

    private fun onCreateFileResult(result: Path?) {
        if (result == null) {
            finish()
            return
        }
        // The picker was open for as long as the user took: look at the source again right before the copy.
        lifecycleScope.launch {
            if (sourceRejected()) {
                showToast(R.string.save_as_error)
            } else {
                FileJobService.save(intent.saveAsPath!!, result, this@SaveAsActivity)
            }
            finish()
        }
    }
}

/**
 * Ordo copies the source with its own access, so another app gets to name only a content URI it granted the read of
 * (file:// from other apps has been forbidden since Android 7).
 */
internal fun saveAsSourceAccepted(
    uris: List<String>,
    readGranted: Boolean,
    grantChecked: List<String> = uris
): Boolean =
    readGranted && uris.isNotEmpty() &&
        uris.all { it.startsWith("content://", ignoreCase = true) && it in grantChecked }
