/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.activity.result.contract.ActivityResultContract
import androidx.fragment.app.commit
import java8.nio.file.Path
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.home.HomeCategory
import me.zhanghai.android.files.util.createIntent
import me.zhanghai.android.files.util.extraPath
import me.zhanghai.android.files.util.putArgs

class FileListActivity : AppActivity() {
    private lateinit var fragment: FileListFragment

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Calls ensureSubDecor().
        findViewById<View>(android.R.id.content)
        if (savedInstanceState == null) {
            val (admitted, isOwnStart) = FileListOrigin.admit(intent)
            fragment = FileListFragment().putArgs(FileListFragment.Args(admitted, isOwnStart))
            supportFragmentManager.commit { add(android.R.id.content, fragment) }
        } else {
            fragment = supportFragmentManager.findFragmentById(android.R.id.content)
                as FileListFragment
        }
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (fragment.onKeyShortcut(keyCode, event)) {
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }

    companion object {
        fun createViewIntent(path: Path): Intent =
            own(FileListActivity::class.createIntent())
                .setAction(Intent.ACTION_VIEW)
                .apply { extraPath = path }

        /**
         * For intents that leave the process (launcher shortcut, PendingIntent). From API 26 the system starts the not
         * exported [FileListLaunchActivity] as Ordo, which makes the stamp when it runs. Before that the launcher
         * starts the target itself, so it must be the exported [FileListActivity]: no stamp, a plain view of a folder
         * (private folders are refused there, as for any foreign start).
         */
        fun createLaunchIntent(path: Path): Intent =
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                FileListLaunchActivity::class.createIntent()
            } else {
                FileListActivity::class.createIntent()
            }).apply { extraPath = path }

        /** Opens the containing folder and asks its normal file list to reveal and select [path]. */
        fun createShowInFolderIntent(path: Path): Intent =
            createViewIntent(path.parent ?: path)
                .putExtra(EXTRA_FOCUS_PATH, path.toUri().toString())

        fun createCategoryIntent(category: HomeCategory): Intent =
            own(FileListActivity::class.createIntent())
                .putExtra(EXTRA_HOME_CATEGORY, category.name)

        fun createSearchIntent(): Intent =
            own(FileListActivity::class.createIntent()).putExtra(EXTRA_SEARCH, true)

        /** Marks an intent as Ordo's own start; see [FileListOrigin]. */
        fun own(intent: Intent): Intent = FileListOrigin.stamp(intent)

        const val EXTRA_SEARCH = "me.zhanghai.android.files.extra.SEARCH"

        const val EXTRA_HOME_CATEGORY = "me.zhanghai.android.files.extra.HOME_CATEGORY"

        const val EXTRA_FOCUS_PATH = "me.zhanghai.android.files.extra.FOCUS_PATH"
    }

    class OpenFileContract : ActivityResultContract<List<MimeType>, Path?>() {
        override fun createIntent(context: Context, input: List<MimeType>): Intent =
            own(FileListActivity::class.createIntent())
                .setAction(Intent.ACTION_OPEN_DOCUMENT)
                .setType(MimeType.ANY.value)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_MIME_TYPES, input.map { it.value }.toTypedArray())

        override fun parseResult(resultCode: Int, intent: Intent?): Path? =
            if (resultCode == RESULT_OK) intent?.extraPath else null
    }

    class CreateFileContract : ActivityResultContract<Triple<MimeType, String?, Path?>, Path?>() {
        override fun createIntent(
            context: Context,
            input: Triple<MimeType, String?, Path?>
        ): Intent =
            own(FileListActivity::class.createIntent())
                .setAction(Intent.ACTION_CREATE_DOCUMENT)
                .setType(input.first.value)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .apply {
                    input.second?.let { putExtra(Intent.EXTRA_TITLE, it) }
                    input.third?.let { extraPath = it }
                }

        override fun parseResult(resultCode: Int, intent: Intent?): Path? =
            if (resultCode == RESULT_OK) intent?.extraPath else null
    }

    class OpenDirectoryContract : ActivityResultContract<Path?, Path?>() {
        override fun createIntent(context: Context, input: Path?): Intent =
            own(FileListActivity::class.createIntent())
                .setAction(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .apply { input?.let { extraPath = it } }

        override fun parseResult(resultCode: Int, intent: Intent?): Path? =
            if (resultCode == RESULT_OK) intent?.extraPath else null
    }
}
