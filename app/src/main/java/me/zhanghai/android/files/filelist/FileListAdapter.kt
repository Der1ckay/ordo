/*
 * Copyright (c) 2018 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.content.Context
import android.os.Build
import android.os.Environment
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import java8.nio.file.Path
import java8.nio.file.Paths
import me.zhanghai.android.fastscroll.PopupTextProvider
import me.zhanghai.android.files.R
import me.zhanghai.android.files.coil.AppIconPackageName
import me.zhanghai.android.files.coil.RecipeThumbnailRequestTag
import me.zhanghai.android.files.compat.foregroundCompat
import me.zhanghai.android.files.compat.getDrawableCompat
import me.zhanghai.android.files.compat.isSingleLineCompat
import me.zhanghai.android.files.databinding.FileItemGridBinding
import me.zhanghai.android.files.databinding.FileItemListBinding
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.fileSize
import me.zhanghai.android.files.file.formatShort
import me.zhanghai.android.files.file.iconRes
import me.zhanghai.android.files.file.bindFolderIcon
import me.zhanghai.android.files.file.isApk
import me.zhanghai.android.files.provider.archive.isArchivePath
import me.zhanghai.android.files.provider.common.isEncrypted
import me.zhanghai.android.files.provider.linux.isLinuxPath
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.ui.AnimatedListAdapter
import me.zhanghai.android.files.ui.WordBreaks
import me.zhanghai.android.files.ui.AspectRatioFrameLayout
import me.zhanghai.android.files.ui.CheckableForegroundLinearLayout
import me.zhanghai.android.files.ui.CheckableItemBackground
import me.zhanghai.android.files.util.dpToDimensionPixelSize
import me.zhanghai.android.files.util.isMaterial3Theme
import me.zhanghai.android.files.util.layoutInflater
import me.zhanghai.android.files.util.valueCompat
import java.time.Instant
import java.util.Locale
import java.util.TimeZone

class FileListAdapter(
    private val listener: Listener
) : AnimatedListAdapter<FileItem, FileListAdapter.ViewHolder>(CALLBACK), PopupTextProvider {
    private var isSearching = false

    private fun isInternalStoragePath(path: Path): Boolean {
        val storageRoot = Paths.get(Environment.getExternalStorageDirectory().path).normalize()
        return path.normalize().startsWith(storageRoot)
    }

    private lateinit var _viewType: FileViewType
    var viewType: FileViewType
        get() = _viewType
        set(value) {
            _viewType = value
            if (!isSearching) {
                super.replace(list, true)
            }
        }

    private lateinit var _sortOptions: FileSortOptions
    var sortOptions: FileSortOptions
        get() = _sortOptions
        set(value) {
            _sortOptions = value
            if (!isSearching) {
                val sortedList = list.sortedWith(value.createComparator())
                super.replace(sortedList, true)
                rebuildFilePositionMap()
            }
        }

    var pickOptions: PickOptions? = null
        set(value) {
            field = value
            notifyItemRangeChanged(0, itemCount, PAYLOAD_STATE_CHANGED)
        }

    private val selectedFiles = fileItemSetOf()

    var isSelectionModeActive = false

    private val filePositionMap = mutableMapOf<Path, Int>()

    private lateinit var _nameEllipsize: TextUtils.TruncateAt
    var nameEllipsize: TextUtils.TruncateAt
        get() = _nameEllipsize
        set(value) {
            _nameEllipsize = value
            notifyItemRangeChanged(0, itemCount, PAYLOAD_STATE_CHANGED)
        }

    fun replaceSelectedFiles(files: FileItemSet) {
        val changedFiles = fileItemSetOf()
        val iterator = selectedFiles.iterator()
        while (iterator.hasNext()) {
            val file = iterator.next()
            if (file !in files) {
                iterator.remove()
                changedFiles.add(file)
            }
        }
        for (file in files) {
            if (file !in selectedFiles) {
                selectedFiles.add(file)
                changedFiles.add(file)
            }
        }
        for (file in changedFiles) {
            val position = filePositionMap[file.path]
            position?.let { notifyItemChanged(it, PAYLOAD_STATE_CHANGED) }
        }
    }

    private fun selectFile(file: FileItem) {
        if (!isFileSelectable(file)) {
            return
        }
        val selected = file in selectedFiles
        val pickOptions = pickOptions
        if (!selected && pickOptions != null && !pickOptions.allowMultiple) {
            listener.clearSelectedFiles()
        }
        listener.selectFile(file, !selected)
    }

    private fun selectableFiles(): FileItemSet {
        val files = fileItemSetOf()
        for (index in 0..<itemCount) {
            val file = getItem(index)
            if (isFileSelectable(file)) {
                files.add(file)
            }
        }
        return files
    }

    fun areAllFilesSelected(): Boolean {
        val files = selectableFiles()
        return files.isNotEmpty() && files.all { it in selectedFiles }
    }

    fun selectAllFiles() {
        listener.selectFiles(selectableFiles(), true)
    }

    fun unselectAllFiles() {
        listener.selectFiles(selectableFiles(), false)
    }

    private fun isFileSelectable(file: FileItem): Boolean {
        val pickOptions = pickOptions ?: return true
        return when (pickOptions.mode) {
            PickOptions.Mode.OPEN_FILE, PickOptions.Mode.CREATE_FILE ->
                !file.attributes.isDirectory &&
                    pickOptions.mimeTypes.any { it.match(file.mimeType) }
            PickOptions.Mode.OPEN_DIRECTORY -> file.attributes.isDirectory
        }
    }

    override fun clear() {
        super.clear()

        rebuildFilePositionMap()
    }

    @Deprecated("", ReplaceWith("replaceListAndSearching(list, searching)"))
    override fun replace(list: List<FileItem>, clear: Boolean) {
        throw UnsupportedOperationException()
    }

    fun replaceListAndIsSearching(list: List<FileItem>, isSearching: Boolean) {
        val clear = this.isSearching != isSearching
        this.isSearching = isSearching
        val sortedList = if (!isSearching) list.sortedWith(sortOptions.createComparator()) else list
        super.replace(sortedList, clear)
        rebuildFilePositionMap()
    }

    private fun rebuildFilePositionMap() {
        filePositionMap.clear()
        for (index in 0..<itemCount) {
            val file = getItem(index)
            filePositionMap[file.path] = index
        }
    }

    override fun getItemViewType(position: Int): Int = viewType.ordinal

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val viewType = FileViewType.entries[viewType]
        val inflater = parent.context.layoutInflater
        val holder = if (viewType.isGrid) {
            ViewHolder(FileItemGridBinding.inflate(inflater, parent, false))
        } else {
            ViewHolder(FileItemListBinding.inflate(inflater, parent, false))
        }
        holder.applyItemSize(viewType)
        return holder.apply {
            itemLayout.apply {
                val context = context
                val isMaterial3Theme = context.isMaterial3Theme
                if (viewType.isGrid && isMaterial3Theme) {
                    foregroundCompat =
                        context.getDrawableCompat(R.drawable.file_item_grid_foreground_material3)
                }
                background = if (viewType.isGrid && isMaterial3Theme) {
                    CheckableItemBackground.create(4f, 12f, context)
                } else {
                    CheckableItemBackground.create(0f, 0f, context)
                }
            }
            thumbnailOutlineView?.apply {
                val context = context
                if (context.isMaterial3Theme) {
                    background = context.getDrawableCompat(
                        R.drawable.file_item_grid_thumbnail_outline_material3
                    )
                }
            }
            // The compact grid hides the menu button, so its menu hangs off the tile itself.
            val isCompactGrid = viewType.isGrid && viewType.size.isCompactGrid
            popupMenu = PopupMenu(menuButton.context, if (isCompactGrid) itemLayout else menuButton)
                .apply { inflate(R.menu.file_item) }
            menuButton.setOnClickListener { popupMenu.show() }
        }
    }

    private fun ViewHolder.applyItemSize(viewType: FileViewType) {
        val context = itemView.context
        val size = viewType.size
        if (!viewType.isGrid) {
            // A minimum, so that two lines of text at a large font size grow the row instead of being cut.
            itemLayout.minimumHeight = context.dpToDimensionPixelSize(size.listItemHeightDp)
            // The icon layout is the tap box: the thumbnail with 21 dp around it.
            val iconLayoutSize = context.dpToDimensionPixelSize(size.listThumbnailSizeDp + 21)
            iconLayout.updateLayoutParams {
                width = iconLayoutSize
                height = iconLayoutSize
            }
            val thumbnailSize = context.dpToDimensionPixelSize(size.listThumbnailSizeDp)
            thumbnailImage.updateLayoutParams {
                width = thumbnailSize
                height = thumbnailSize
            }
            val iconSize = context.dpToDimensionPixelSize(size.listIconSizeDp)
            iconImage.updateLayoutParams {
                width = iconSize
                height = iconSize
            }
        } else if (size.isCompactGrid) {
            // Narrow tiles have no room for the icon and the menu button next to the name; a long
            // press selects the file and a second one on it opens the menu.
            iconLayout.isVisible = false
            menuButton.isVisible = false
            val margin = context.dpToDimensionPixelSize(8)
            val nameRowMinHeight = context.dpToDimensionPixelSize(55)
            val nameRowGap = context.dpToDimensionPixelSize(5)
            val namePadding = context.dpToDimensionPixelSize(3)
            // The horizontal spacing comes from the item decoration in FileListFragment.
            (thumbnailImage.parent as AspectRatioFrameLayout).apply {
                ratio = 1f
                updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    marginStart = 0
                    marginEnd = 0
                    topMargin = margin
                }
            }
            (nameText.parent as View).apply {
                minimumHeight = nameRowMinHeight
                updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = nameRowGap }
            }
            nameText.updatePaddingRelative(start = namePadding, end = namePadding)
            if (size == FileItemSize.SMALL) {
                // Keeps typical file names from breaking in the middle of the extension.
                nameText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            }
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        throw UnsupportedOperationException()
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: List<Any>) {
        val file = getItem(position)
        val isDirectory = file.attributes.isDirectory
        val isEnabled = isFileSelectable(file) || isDirectory
        holder.itemLayout.isEnabled = isEnabled
        holder.menuButton.isEnabled = isEnabled
        val menu = holder.popupMenu.menu
        val path = file.path
        val hasPickOptions = pickOptions != null
        val isReadOnly = path.fileSystem.isReadOnly
        menu.findItem(R.id.action_folder_color).isVisible = file.canSetFolderColor
        menu.findItem(R.id.action_create_shortcut).isVisible =
            folderShortcutAvailable(path.isLinuxPath, isDirectory, Build.VERSION.SDK_INT)
        menu.findItem(R.id.action_cut).isVisible = !hasPickOptions && !isReadOnly
        menu.findItem(R.id.action_copy).isVisible = !hasPickOptions
        menu.findItem(R.id.action_move_to).isVisible =
            !hasPickOptions && !isReadOnly && !file.path.isArchivePath
        menu.findItem(R.id.action_copy_to).isVisible = !hasPickOptions && !file.path.isArchivePath
        val checked = file in selectedFiles
        holder.itemLayout.isChecked = checked
        if (viewType.isGrid) {
            val context = holder.itemView.context
            val isInternalStorage = isInternalStoragePath(path)
            holder.itemLayout.background = if (isInternalStorage) {
                context.getDrawableCompat(R.drawable.file_item_grid_selection_background)
            } else if (context.isMaterial3Theme) {
                CheckableItemBackground.create(4f, 12f, context)
            } else {
                CheckableItemBackground.create(0f, 0f, context)
            }
            holder.itemView.findViewById<ImageView>(R.id.selectionBadgeImage)?.setImageResource(
                if (isInternalStorage) R.drawable.checkable_badge_internal_18dp
                else R.drawable.checkable_badge_18dp
            )
        }
        holder.nameText.apply {
            if (isSingleLineCompat) {
                val nameEllipsize = nameEllipsize
                ellipsize = nameEllipsize
                isSelected = nameEllipsize == TextUtils.TruncateAt.MARQUEE
            }
        }
        if (payloads.isNotEmpty()) {
            return
        }
        bindViewHolderAnimation(holder)
        holder.itemLayout.apply {
            setOnClickListener {
                if (selectedFiles.isEmpty() && !isSelectionModeActive) {
                    listener.openFile(file)
                } else {
                    selectFile(file)
                }
            }
            setOnLongClickListener {
                if (selectedFiles.isEmpty()) {
                    selectFile(file)
                } else if (viewType.isGrid && viewType.size.isCompactGrid && selectedFiles.size == 1 &&
                    file in selectedFiles
                ) {
                    holder.popupMenu.show()
                } else {
                    listener.openFile(file)
                }
                true
            }
        }
        holder.iconLayout.setOnClickListener { selectFile(file) }
        val iconRes = file.mimeType.iconRes
        holder.iconImage.apply {
            isVisible = true
            setImageResource(iconRes)
        }
        holder.iconImage.bindFolderIcon(path, isDirectory) { description ->
            holder.nameText.contentDescription = description?.let { "${file.name}, $it" }
        }
        holder.directoryThumbnailImage?.bindFolderIcon(path, isDirectory)
        holder.directoryThumbnailImage?.isVisible = isDirectory
        holder.thumbnailOutlineView?.isVisible = !isDirectory
        val supportsThumbnail = file.supportsThumbnail
        val shouldLoadThumbnailIcon = supportsThumbnail && holder.thumbnailIconImage != null &&
            file.mimeType.isApk
        val attributes = file.attributes
        holder.thumbnailIconImage?.apply {
            dispose()
            isVisible = !isDirectory
            setImageResource(iconRes)
            if (shouldLoadThumbnailIcon) {
                load(path to attributes)
            }
        }
        holder.thumbnailImage.apply {
            val shouldLoadThumbnail = supportsThumbnail && !shouldLoadThumbnailIcon
            isVisible = shouldLoadThumbnail
            if (shouldLoadThumbnail) {
                load(path to attributes) {
                    tag(RecipeThumbnailRequestTag::class.java, RecipeThumbnailRequestTag)
                    listener { _, _ ->
                        val iconImage = holder.thumbnailIconImage ?: holder.iconImage
                        iconImage.isVisible = false
                    }
                }
            } else {
                dispose()
                setImageDrawable(null)
            }
        }
        holder.appIconBadgeImage.apply {
            dispose()
            setImageDrawable(null)
            val appDirectoryPackageName = file.appDirectoryPackageName
            val hasAppIconBadge = appDirectoryPackageName != null
            isVisible = hasAppIconBadge
            if (hasAppIconBadge) {
                load(AppIconPackageName(appDirectoryPackageName!!))
            }
        }
        holder.badgeImage.apply {
            val badgeIconRes = if (file.attributesNoFollowLinks.isSymbolicLink) {
                if (file.isSymbolicLinkBroken) {
                    R.drawable.error_badge_icon_18dp
                } else {
                    R.drawable.symbolic_link_badge_icon_18dp
                }
            } else if (file.attributesNoFollowLinks.isEncrypted()) {
                R.drawable.encrypted_badge_icon_18dp
            } else {
                null
            }
            val hasBadge = badgeIconRes != null
            isVisible = hasBadge
            if (hasBadge) {
                setImageResource(badgeIconRes!!)
            } else {
                setImageDrawable(null)
            }
        }
        // The grid shows names on two lines; they wrap after a dot, dash, underscore or inner capital, never inside a
        // word (a single long word becomes one line shortened in the middle).
        if (viewType.isGrid) {
            holder.nameText.maxLines = 2
            holder.nameText.ellipsize = android.text.TextUtils.TruncateAt.END
            holder.nameText.text = WordBreaks.breakableName(file.name)
            WordBreaks.keepWordsWhole(holder.nameText)
        } else {
            holder.nameText.text = file.name
        }
        holder.descriptionText?.text = if (isDirectory) {
            null
        } else {
            val context = holder.descriptionText!!.context
            val lastModificationTime = formatDate(attributes.lastModifiedTime().toInstant(), context)
            val size = attributes.fileSize.formatHumanReadable(context)
            val descriptionSeparator = context.getString(R.string.file_item_description_separator)
            listOf(lastModificationTime, size).joinToString(descriptionSeparator)
        }
        val isArchivePath = path.isArchivePath
        menu.findItem(R.id.action_copy)
            .setTitle(if (isArchivePath) R.string.file_item_action_extract else R.string.copy)
        menu.findItem(R.id.action_delete).isVisible = !isReadOnly
        menu.findItem(R.id.action_rename).isVisible = !isReadOnly
        menu.findItem(R.id.action_extract).isVisible = file.isArchiveFile
        menu.findItem(R.id.action_archive).isVisible = !isArchivePath
        menu.findItem(R.id.action_add_bookmark).isVisible = isDirectory
        holder.popupMenu.setOnMenuItemClickListener {
            when (it.itemId) {
                R.id.action_open_with -> {
                    listener.openFileWith(file)
                    true
                }
                R.id.action_cut -> {
                    listener.cutFile(file)
                    true
                }
                R.id.action_copy -> {
                    listener.copyFile(file)
                    true
                }
                R.id.action_copy_to -> {
                    listener.transferFileTo(file, true)
                    true
                }
                R.id.action_move_to -> {
                    listener.transferFileTo(file, false)
                    true
                }
                R.id.action_delete -> {
                    listener.confirmDeleteFile(file)
                    true
                }
                R.id.action_folder_color -> {
                    listener.showFolderColorDialog(listOf(file))
                    true
                }
                R.id.action_rename -> {
                    listener.showRenameFileDialog(file)
                    true
                }
                R.id.action_extract -> {
                    listener.extractFile(file)
                    true
                }
                R.id.action_archive -> {
                    listener.showCreateArchiveDialog(file)
                    true
                }
                R.id.action_share -> {
                    listener.shareFile(file)
                    true
                }
                R.id.action_copy_path -> {
                    listener.copyPath(file)
                    true
                }
                R.id.action_add_bookmark -> {
                    listener.addBookmark(file)
                    true
                }
                R.id.action_create_shortcut -> {
                    listener.createShortcut(file)
                    true
                }
                R.id.action_properties -> {
                    listener.showPropertiesDialog(file)
                    true
                }
                else -> false
            }
        }
    }

    // Formatting a date is one of the slower steps of binding a row (measured: about 0.2 ms of 1.2). Its text only
    // depends on the day (on the minute for today), so the files of one day share it.
    private val dateTexts = HashMap<Long, String>()
    private var dateTextsToday = 0L
    private var dateTextsStyle: Pair<String, Boolean>? = null

    private fun formatDate(instant: Instant, context: Context): String {
        val timeZone = TimeZone.getDefault()
        val time = instant.toEpochMilli()
        val now = System.currentTimeMillis()
        val day = Math.floorDiv(time + timeZone.getOffset(time), DAY_MILLIS)
        val today = Math.floorDiv(now + timeZone.getOffset(now), DAY_MILLIS)
        // Other days read differently once today is another day or year, times once the time zone or the 12/24-hour
        // setting changes (neither recreates the screen), and the cache must not grow without end.
        val style = timeZone.id to DateFormat.is24HourFormat(context)
        if (today != dateTextsToday || style != dateTextsStyle || dateTexts.size > 2000) {
            dateTexts.clear()
            dateTextsToday = today
            dateTextsStyle = style
        }
        // Today shows the time; minutes get keys below every day number.
        val key = if (day == today) Long.MIN_VALUE + Math.floorDiv(time, 60_000L) else day
        return dateTexts.getOrPut(key) { instant.formatShort(context) }
    }

    override fun getPopupText(view: View, position: Int): CharSequence {
        val file = getItem(position)
        return when (sortOptions.by) {
            FileSortOptions.By.NAME -> file.name.take(1).uppercase(Locale.getDefault())
            FileSortOptions.By.TYPE -> file.extension.uppercase(Locale.getDefault())
            FileSortOptions.By.SIZE -> file.attributes.fileSize.formatHumanReadable(view.context)
            FileSortOptions.By.LAST_MODIFIED ->
                file.attributes.lastModifiedTime().toInstant().formatShort(view.context)
        }
    }

    override val isAnimationEnabled: Boolean
        get() = Settings.FILE_LIST_ANIMATION.valueCompat

    companion object {
        private val PAYLOAD_STATE_CHANGED = Any()

        private const val DAY_MILLIS = 86_400_000L

        private val CALLBACK = object : DiffUtil.ItemCallback<FileItem>() {
            override fun areItemsTheSame(oldItem: FileItem, newItem: FileItem): Boolean =
                oldItem.path == newItem.path

            // Not ==: that is never true after a reload and would rebind every file, thumbnail included.
            override fun areContentsTheSame(oldItem: FileItem, newItem: FileItem): Boolean =
                oldItem.showsSameAs(newItem)
        }
    }

    class ViewHolder private constructor(
        root: View,
        val itemLayout: CheckableForegroundLinearLayout,
        val iconLayout: View,
        val iconImage: ImageView,
        val directoryThumbnailImage: ImageView?,
        val thumbnailOutlineView: View?,
        val thumbnailIconImage: ImageView?,
        val thumbnailImage: ImageView,
        val appIconBadgeImage: ImageView,
        val badgeImage: ImageView,
        val nameText: TextView,
        val descriptionText: TextView?,
        val menuButton: ImageButton
    ) : RecyclerView.ViewHolder(root) {
        constructor(binding: FileItemListBinding) : this(
            binding.root,
            binding.itemLayout,
            binding.iconLayout,
            binding.iconImage,
            null,
            null,
            null,
            binding.thumbnailImage,
            binding.appIconBadgeImage,
            binding.badgeImage,
            binding.nameText,
            binding.descriptionText,
            binding.menuButton
        )

        constructor(binding: FileItemGridBinding) : this(
            binding.root,
            binding.itemLayout,
            binding.iconLayout,
            binding.iconImage,
            binding.directoryThumbnailImage,
            binding.thumbnailOutlineView,
            binding.thumbnailIconImage,
            binding.thumbnailImage,
            binding.appIconBadgeImage,
            binding.badgeImage,
            binding.nameText,
            null,
            binding.menuButton
        )

        lateinit var popupMenu: PopupMenu
    }

    interface Listener {
        fun clearSelectedFiles()
        fun selectFile(file: FileItem, selected: Boolean)
        fun selectFiles(files: FileItemSet, selected: Boolean)
        fun openFile(file: FileItem)
        fun openFileWith(file: FileItem)
        fun cutFile(file: FileItem)
        fun copyFile(file: FileItem)
        fun transferFileTo(file: FileItem, copy: Boolean)
        fun confirmDeleteFile(file: FileItem)
        fun showFolderColorDialog(files: Collection<FileItem>)
        fun showRenameFileDialog(file: FileItem)
        fun extractFile(file: FileItem)
        fun showCreateArchiveDialog(file: FileItem)
        fun shareFile(file: FileItem)
        fun copyPath(file: FileItem)
        fun addBookmark(file: FileItem)
        fun createShortcut(file: FileItem)
        fun showPropertiesDialog(file: FileItem)
    }
}
