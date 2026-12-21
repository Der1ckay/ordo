/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.content.Context
import android.graphics.Bitmap
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.media.ThumbnailUtils
import android.provider.MediaStore
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.util.Size
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.view.setPadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import java.io.File
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.filejob.FileJobService
import me.zhanghai.android.files.filelist.OpenFileActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.util.showToast

/**
 * Fast media browser: horizontal folder tabs, a plain file list, and direct Vault actions.
 * It uses MediaStore for indexing and Ordo's existing viewers and encrypted Vault job.
 */
class MediaFoldersActivity : AppActivity() {
    private lateinit var toolbar: Toolbar
    private lateinit var tabs: LinearLayout
    private lateinit var adapter: MediaAdapter
    private lateinit var mediaList: RecyclerView
    private var isVideo = false
    private var showHidden = false
    private var media: List<MediaFile> = emptyList()
    private var folders: List<MediaFolder> = emptyList()
    private var selectedFolder: String? = null
    private val selectedPaths = linkedSetOf<Path>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        findViewById<View>(android.R.id.content)
        isVideo = intent.getBooleanExtra(EXTRA_IS_VIDEO, false)
        showHidden = getPreferences(MODE_PRIVATE).getBoolean(KEY_SHOW_HIDDEN, false)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        toolbar = Toolbar(this).apply {
            title = if (isVideo) "Videos" else "Images"
            setNavigationIcon(android.R.drawable.ic_media_previous)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, resources.getDimensionPixelSize(R.dimen.phi_55)))

        val tabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
        }
        tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(resources.getDimensionPixelSize(R.dimen.space_gutter), 0,
                resources.getDimensionPixelSize(R.dimen.space_gutter), 0)
        }
        tabsScroll.addView(tabs)
        root.addView(tabsScroll, LinearLayout.LayoutParams(-1, resources.getDimensionPixelSize(R.dimen.phi_55)))

        val list = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MediaFoldersActivity, 3)
            clipToPadding = false
            setPadding(0, resources.getDimensionPixelSize(R.dimen.list_vertical_padding), 0,
                resources.getDimensionPixelSize(R.dimen.list_vertical_padding))
        }
        adapter = MediaAdapter()
        mediaList = list
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        // AppActivity draws edge-to-edge. Keep the toolbar and every control below the status bar and above navigation.
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(left = insets.left, top = insets.top, right = insets.right, bottom = insets.bottom)
            windowInsets
        }
        ViewCompat.requestApplyInsets(root)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(false)
        loadMedia()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_HIDDEN, Menu.NONE, if (showHidden) "Hide hidden media" else "Show hidden media")
            .setCheckable(true).setChecked(showHidden).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        menu.add(Menu.NONE, MENU_MOVE_VAULT, Menu.NONE, "Move to Vault").apply {
            setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            isVisible = selectedPaths.isNotEmpty()
        }
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(MENU_HIDDEN)?.isChecked = showHidden
        menu.findItem(MENU_HIDDEN)?.title = if (showHidden) "Hide hidden media" else "Show hidden media"
        menu.findItem(MENU_MOVE_VAULT)?.isVisible = selectedPaths.isNotEmpty()
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        MENU_HIDDEN -> {
            showHidden = !showHidden
            getPreferences(MODE_PRIVATE).edit().putBoolean(KEY_SHOW_HIDDEN, showHidden).apply()
            loadMedia()
            true
        }
        MENU_MOVE_VAULT -> {
            val paths = selectedPaths.toList()
            if (paths.isNotEmpty()) {
                FileJobService.moveToVault(paths, this)
                selectedPaths.clear()
                updateSelection()
            }
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    private fun loadMedia() {
        selectedPaths.clear()
        toolbar.subtitle = "Loading…"
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { queryMedia() }
            media = loaded
            folders = media.groupBy { it.parent }.map { (path, files) ->
                MediaFolder(path, File(path).name.ifEmpty { path }, files.size)
            }.sortedBy { it.name.lowercase() }
            if (selectedFolder == null || folders.none { it.path == selectedFolder }) selectedFolder = folders.firstOrNull()?.path
            renderTabs()
            showFolderContents()
            invalidateOptionsMenu()
        }
    }

    private fun queryMedia(): List<MediaFile> {
        val root = Environment.getExternalStorageDirectory().absolutePath
        val result = mutableListOf<MediaFile>()
        val volumes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.getExternalVolumeNames(this).ifEmpty { setOf(MediaStore.VOLUME_EXTERNAL) }
        } else {
            setOf("external")
        }
        try {
            volumes.forEach { volume ->
                contentResolver.query(
                    MediaStore.Files.getContentUri(volume),
                    arrayOf(
                        MediaStore.Files.FileColumns.DATA,
                        MediaStore.Files.FileColumns.MIME_TYPE,
                        MediaStore.Files.FileColumns.SIZE,
                        MediaStore.Files.FileColumns.DATE_MODIFIED
                    ),
                    null, null, null
                )?.use { cursor ->
                    val dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
                    val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                    val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                    val modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(dataIndex) ?: continue
                        val mime = cursor.getString(mimeIndex).orEmpty()
                        if (if (isVideo) !mime.startsWith("video/") else !mime.startsWith("image/")) continue
                        val relative = path.removePrefix("$root/")
                        val file = File(path)
                        if (!showHidden && (
                            relative.split('/').any { it.startsWith(".") } ||
                            generateSequence(file.parentFile) { it.parentFile }
                                .any { File(it, ".nomedia").isFile }
                        )) continue
                        if (!file.isFile) continue
                        result += MediaFile(
                            Paths.get(path), file.name, mime, file.parent.orEmpty(),
                            cursor.getLong(sizeIndex).coerceAtLeast(0), cursor.getLong(modifiedIndex)
                        )
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            showToast("Unable to read media")
        }
        return result.distinctBy { it.path }.sortedByDescending { it.modified }
    }

    private fun renderTabs() {
        tabs.removeAllViews()
        folders.forEach { folder ->
            val selected = folder.path == selectedFolder
            val tab = TextView(this).apply {
                text = "${folder.name} · ${folder.count}"
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(resources.getDimensionPixelSize(R.dimen.space_gutter), 0,
                    resources.getDimensionPixelSize(R.dimen.space_gutter), 0)
                if (selected) setTextColor(getColor(R.color.color_primary))
                setTypeface(typeface, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                isClickable = true
                isFocusable = true
                setBackgroundResource(android.R.drawable.list_selector_background)
                setOnClickListener {
                    selectedFolder = folder.path
                    selectedPaths.clear()
                    renderTabs()
                    showFolderContents()
                    updateSelection()
                }
            }
            tabs.addView(tab, LinearLayout.LayoutParams(-2, -1).apply {
                marginEnd = resources.getDimensionPixelSize(R.dimen.space_item)
            })
        }
    }

    private fun showFolderContents() {
        adapter.items = media.filter { it.parent == selectedFolder }
        toolbar.subtitle = selectedFolder?.let { File(it).absolutePath }
        updateSelection()
    }

    private fun toggleSelection(file: MediaFile) {
        if (!selectedPaths.add(file.path)) selectedPaths.remove(file.path)
        adapter.notifyDataSetChanged()
        updateSelection()
    }

    private fun updateSelection() {
        toolbar.subtitle = if (selectedPaths.isEmpty()) {
            selectedFolder?.let { File(it).name }
        } else {
            "${selectedPaths.size} selected"
        }
        invalidateOptionsMenu()
    }

    private inner class MediaAdapter : RecyclerView.Adapter<MediaAdapter.Holder>() {
        var items: List<MediaFile> = emptyList()
            set(value) { field = value; notifyDataSetChanged() }

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val root = LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(5, 5, 5, 8)
                isClickable = true
                isFocusable = true
                setBackgroundResource(android.R.drawable.list_selector_background)
            }
            val thumbnail = ImageView(parent.context).apply {
                layoutParams = LinearLayout.LayoutParams(-1, (116 * resources.displayMetrics.density).toInt())
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 8 * resources.displayMetrics.density
                    setColor(0x22000000)
                }
                clipToOutline = true
            }
            val label = TextView(parent.context).apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2)
                gravity = Gravity.CENTER
                maxLines = 1
                textSize = 12f
                setPadding(0, 5, 0, 0)
            }
            val check = CheckBox(parent.context).apply { isVisible = false }
            root.addView(thumbnail)
            root.addView(label)
            root.addView(check)
            return Holder(root, thumbnail, label, check)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val file = items[position]
            holder.thumbnail.tag = file.path.toString()
            if (isVideo) {
                holder.thumbnail.dispose()
                holder.thumbnail.setImageResource(android.R.drawable.ic_media_play)
                lifecycleScope.launch {
                    val bitmap = withContext(Dispatchers.IO) { createVideoThumbnail(file.path.toString()) }
                    if (holder.thumbnail.tag == file.path.toString()) {
                        if (bitmap != null) holder.thumbnail.load(bitmap)
                        else holder.thumbnail.setImageResource(android.R.drawable.ic_media_play)
                    }
                }
            } else {
                holder.thumbnail.load(File(file.path.toString())) {
                    placeholder(android.R.drawable.ic_menu_gallery)
                    error(android.R.drawable.ic_menu_gallery)
                    size(256)
                }
            }
            holder.label.text = android.text.format.Formatter.formatShortFileSize(this@MediaFoldersActivity, file.size)
            holder.check.isChecked = file.path in selectedPaths
            holder.check.isVisible = selectedPaths.isNotEmpty()
            holder.itemView.setOnClickListener {
                if (selectedPaths.isNotEmpty()) toggleSelection(file)
                else startActivity(OpenFileActivity.createOwnIntent(file.path, MimeType.guessFromPath(file.path.toString())))
            }
            holder.itemView.setOnLongClickListener { toggleSelection(file); true }
            holder.check.setOnClickListener { toggleSelection(file) }
        }

        override fun onViewRecycled(holder: Holder) {
            holder.thumbnail.dispose()
            holder.thumbnail.tag = null
            holder.thumbnail.setImageDrawable(null)
            super.onViewRecycled(holder)
        }

        inner class Holder(item: View, val thumbnail: ImageView, val label: TextView, val check: CheckBox) :
            RecyclerView.ViewHolder(item)
    }

    private fun createVideoThumbnail(path: String): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ThumbnailUtils.createVideoThumbnail(File(path), Size(192, 192), null)
        } else {
            @Suppress("DEPRECATION")
            ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND)
        }
    } catch (_: Exception) {
        null
    }

    private data class MediaFile(
        val path: Path, val name: String, val mime: String, val parent: String,
        val size: Long, val modified: Long
    )
    private data class MediaFolder(val path: String, val name: String, val count: Int)

    companion object {
        const val EXTRA_IS_VIDEO = "me.zhanghai.android.files.extra.MEDIA_IS_VIDEO"
        private const val KEY_SHOW_HIDDEN = "show_hidden_media"
        private const val MENU_HIDDEN = 1
        private const val MENU_MOVE_VAULT = 2

        fun createIntent(context: Context, isVideo: Boolean) =
            Intent(context, MediaFoldersActivity::class.java).putExtra(EXTRA_IS_VIDEO, isVideo)
    }
}
