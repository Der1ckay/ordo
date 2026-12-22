/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.io.IOException
import java8.nio.file.Path
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.MpegTsSniffer
import me.zhanghai.android.files.file.asMimeType
import me.zhanghai.android.files.file.fileProviderUri
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.file.isImage
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.player.isPlayableAudio
import me.zhanghai.android.files.provider.archive.createArchiveRootPath
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.trash.Trash
import me.zhanghai.android.files.util.createInstallPackageIntent
import me.zhanghai.android.files.util.createViewIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.valueCompat
import me.zhanghai.android.files.viewer.audio.AudioPlayerActivity
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import me.zhanghai.android.files.viewer.pdf.PdfViewerActivity
import me.zhanghai.android.files.viewer.text.TextEditorActivity
import me.zhanghai.android.files.viewer.text.isTextEditorType
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity

class OpenFileActivity : AppActivity() {
    private var isOwnStart = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val intent = intent
        // Only Ordo's own screens may start the installer; a shortcut or another app only gets to see inside the APK.
        isOwnStart = FileListOrigin.consume(intent.getStringExtra(FileListOrigin.EXTRA))
        intent.removeExtra(FileListOrigin.EXTRA)
        val path = intent.extraPath
        if (path == null) {
            finish()
            return
        }
        lifecycleScope.launch {
            // The type comes from the file, never from the intent: this activity is exported, and a type
            // another app names would choose which app gets the file (and whether the installer opens).
            // Everything below works on the resolved name, so a symlink swapped in afterwards changes nothing, and a
            // name outside shared storage looks the same whether it exists or not.
            val shared = withContext(Dispatchers.IO) {
                canonicalSharedFile(path)?.let { canonical ->
                    val isFile = File(canonical).isFile
                    Triple(isFile, Paths.get(canonical), if (isFile) openFileMimeType(canonical) else null)
                }
            }
            if (shared == null) {
                // Never close silently: a tap that does nothing looks like a broken app.
                showToast(R.string.file_open_unavailable)
            } else {
                val (isFile, canonicalPath, mimeType) = shared
                if (!isFile) {
                    showToast(R.string.file_open_unavailable)
                } else if (mimeType != null) {
                    openFile(canonicalPath, mimeType)
                }
            }
            if (!isFinishing && !isApkDialogVisible) finish()
        }
    }

    // This activity is exported for home-screen shortcuts, so any app can call it: only files on shared
    // storage (never Ordo's own data, Android/data, Android/obb or the trash; Android/media only for Ordo's own
    // starts), and the viewer only gets to read.
    private fun canonicalSharedFile(path: Path): String? {
        if (path.isArchivePath || !path.isLinuxPath) {
            return null
        }
        // Android/media only for Ordo's own screens (Recent, lists): another app must not make Ordo hand out a
        // messenger's files; openFile then keeps such a file inside Ordo's own viewers.
        return sharedFileCanonical(path.toString()) { Trash.rootOf(it) != null || isOwnStart && Trash.isSharedMedia(it) }
    }

    private fun openFile(path: Path, mimeType: MimeType) {
        if (Trash.isSharedMedia(path.toString()) &&
            !(mimeType.isImage || mimeType.isVideo || mimeType.isPlayableAudio)) {
            // Only pictures, videos and audio from Android/media, and only in Ordo's viewers: no grant leaves the app.
            showToast(R.string.file_open_unavailable)
            return
        }
        if (mimeType.isApk) {
            openApk(path)
            return
        }
        val intent = if (mimeType.isTextEditorType()) {
            Uri.fromFile(File(path.toString())).createViewIntent(mimeType)
                .setClass(this, TextEditorActivity::class.java)
        } else {
            path.fileProviderUri.createViewIntent(mimeType).apply {
                extraPath = path
                if (mimeType.isImage) {
                    setClass(this@OpenFileActivity, ImageViewerActivity::class.java)
                    ImageViewerActivity.putExtras(this, listOf(path), 0)
                } else if (mimeType == MimeType.PDF) {
                    setClass(this@OpenFileActivity, PdfViewerActivity::class.java)
                } else if (mimeType.isPlayableAudio) {
                    setClass(this@OpenFileActivity, AudioPlayerActivity::class.java)
                    AudioPlayerActivity.putExtras(this, listOf(path), 0)
                } else if (mimeType.isVideo) {
                    setClass(this@OpenFileActivity, VideoPlayerActivity::class.java)
                    VideoPlayerActivity.putExtras(this, listOf(path), 0)
                }
            }
        }
        startActivitySafe(intent)
    }

    private var isApkDialogVisible = false

    private fun openApk(path: Path) {
        if (!isOwnStart) {
            viewApk(path)
            return
        }
        when (Settings.OPEN_APK_DEFAULT_ACTION.valueCompat) {
            OpenApkDefaultAction.INSTALL -> installApk(path)
            OpenApkDefaultAction.VIEW -> viewApk(path)
            OpenApkDefaultAction.ASK -> {
                isApkDialogVisible = true
                MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.file_open_apk_message)
                    .setPositiveButton(R.string.install) { _, _ -> installApk(path) }
                    .setNegativeButton(R.string.view) { _, _ -> viewApk(path) }
                    .setNeutralButton(android.R.string.cancel, null)
                    .setOnDismissListener { finish() }
                    .show()
            }
        }
    }

    private fun installApk(path: Path) {
        startActivitySafe(path.fileProviderUri.createInstallPackageIntent())
    }

    private fun viewApk(path: Path) {
        startActivitySafe(FileListActivity.createViewIntent(path.createArchiveRootPath()))
    }

    private fun openFileMimeType(path: String): MimeType {
        val guessed = MimeType.guessFromPath(path)
        // Same rule as the file list: a ".ts" file that holds an MPEG transport stream is video.
        return if (guessed.value == "application/typescript" && MpegTsSniffer.isMpegTs(path)) {
            MpegTsSniffer.MIME_TYPE.asMimeType()
        } else {
            guessed
        }
    }

    companion object {
        private const val ACTION_OPEN_FILE = "me.zhanghai.android.files.intent.action.OPEN_FILE"

        fun createIntent(path: Path, mimeType: MimeType): Intent =
            Intent(application, OpenFileActivity::class.java)
                .setAction(ACTION_OPEN_FILE)
                .setType(mimeType.value)
                .apply { extraPath = path }

        /** For Ordo's own screens: stamped, so that an APK may be installed from it, see [FileListOrigin]. */
        fun createOwnIntent(path: Path, mimeType: MimeType): Intent =
            FileListOrigin.stamp(createIntent(path, mimeType))
    }
}

/** The resolved name of [path] when [isSharedStorage] accepts it; null otherwise or when it cannot be resolved. */
internal fun sharedFileCanonical(path: String, isSharedStorage: (String) -> Boolean): String? {
    val canonical = try {
        File(path).canonicalPath
    } catch (e: IOException) {
        return null
    }
    return canonical.takeIf(isSharedStorage)
}
