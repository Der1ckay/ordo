/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import java.io.File
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.util.showToast

/** A lightweight folder index that hands file browsing back to Ordo's existing file list. */
class MediaFoldersActivity : AppActivity() {
    private lateinit var content: LinearLayout
    private var showHidden = false
    private var isVideo = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        findViewById<View>(android.R.id.content)
        isVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
        showHidden = getPreferences(MODE_PRIVATE).getBoolean(KEY_SHOW_HIDDEN, false)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val toolbar = Toolbar(this).apply {
            title = if (isVideo) "Videos" else "Images"
            setNavigationIcon(android.R.drawable.ic_media_previous)
            setNavigationOnClickListener { finish() }
            setOnMenuItemClickListener { item ->
                if (item.itemId == MENU_HIDDEN) {
                    showHidden = !showHidden
                    getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_SHOW_HIDDEN, showHidden).apply()
                    invalidateOptionsMenu()
                    loadFolders()
                    true
                } else false
            }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, resources.getDimensionPixelSize(R.dimen.phi_55)
        ))
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                    resources.getDimensionPixelSize(R.dimen.space_gutter),
                    resources.getDimensionPixelSize(R.dimen.space_gutter),
                    resources.getDimensionPixelSize(R.dimen.space_gutter),
                    resources.getDimensionPixelSize(R.dimen.space_gutter)
                )
        }
        root.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(false)
        loadFolders()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_HIDDEN, Menu.NONE, if (showHidden) "Hide hidden media" else "Show hidden media")
            .setCheckable(true).setChecked(showHidden).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    private fun loadFolders() {
        content.removeAllViews()
        val folders = queryFolders()
        if (folders.isEmpty()) {
            content.addView(TextView(this).apply {
                text = "No media folders found"
                gravity = Gravity.CENTER
                setPadding(resources.getDimensionPixelSize(R.dimen.space_gutter))
            }, LinearLayout.LayoutParams(-1, -1))
            return
        }
        content.addView(TextView(this).apply {
            text = "Choose a folder"
            textSize = 14f
            setTextColor(getColor(android.R.color.secondary_text_dark))
            setPadding(0, 0, 0, resources.getDimensionPixelSize(R.dimen.space_item))
        })
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        folders.forEach { folder ->
            val button = TextView(this).apply {
                text = "${folder.name}\n${folder.count} files"
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(resources.getDimensionPixelSize(R.dimen.space_gutter))
                isClickable = true
                isFocusable = true
                background = getDrawable(android.R.drawable.list_selector_background)
                setOnClickListener {
                    startActivity(FileListActivity.createViewIntent(Paths.get(folder.path)))
                }
            }
            row.addView(button, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, resources.getDimensionPixelSize(R.dimen.phi_55)
            ).apply { marginEnd = resources.getDimensionPixelSize(R.dimen.space_item) })
        }
        scroll.addView(row)
        content.addView(scroll)
        content.addView(TextView(this).apply {
            text = if (isVideo) "Folders containing videos" else "Folders containing images"
            textSize = 13f
            setTextColor(getColor(android.R.color.secondary_text_dark))
            setPadding(0, resources.getDimensionPixelSize(R.dimen.space_gutter), 0, 0)
        })
    }

    private fun queryFolders(): List<Folder> {
        val external = Environment.getExternalStorageDirectory().absolutePath
        val folders = linkedMapOf<String, Int>()
        try {
            contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.MIME_TYPE),
                null, null, null
            )?.use { cursor ->
                val dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
                val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataIndex) ?: continue
                    val mime = cursor.getString(mimeIndex).orEmpty()
                    if (if (isVideo) !mime.startsWith("video/") else !mime.startsWith("image/")) continue
                    val relative = path.removePrefix("$external/")
                    if (!showHidden && relative.split('/').any { it.startsWith(".") }) continue
                    val parent = File(path).parent ?: continue
                    folders[parent] = (folders[parent] ?: 0) + 1
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            showToast("Unable to read media folders")
        }
        return folders.map { (path, count) ->
            Folder(path, File(path).name.ifEmpty { path }, count)
        }.sortedBy { it.name.lowercase() }
    }

    private data class Folder(val path: String, val name: String, val count: Int)

    companion object {
        const val EXTRA_IS_VIDEO = "me.zhanghai.android.files.extra.MEDIA_IS_VIDEO"
        private const val KEY_SHOW_HIDDEN = "show_hidden_media"
        private const val MENU_HIDDEN = 1

        fun createIntent(context: Context, isVideo: Boolean) =
            Intent(context, MediaFoldersActivity::class.java).putExtra(EXTRA_IS_VIDEO, isVideo)
    }
}
