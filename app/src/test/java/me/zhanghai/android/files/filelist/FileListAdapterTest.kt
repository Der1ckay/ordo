/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.core.view.isVisible
import java8.nio.file.Paths
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import java.text.Collator
import me.zhanghai.android.files.R
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.player.installTestFileSystem
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileListAdapterTest {
    private lateinit var listener: RecordingListener

    @Before
    fun setUp() {
        useRobolectricApplication()
        installTestFileSystem()
        listener = RecordingListener()
    }

    @Test
    fun listRowsBindNameDescriptionIconAndSelectionAcrossReplacement() {
        val adapter = adapter(FileViewType.LIST)
        val first = file("/items/alpha.txt", MimeType.TEXT_PLAIN, size = 8)
        val second = file("/items/zeta.txt", MimeType.TEXT_PLAIN)
        adapter.replaceListAndIsSearching(listOf(second, first), isSearching = false)

        assertEquals(listOf(first, second), adapter.list)
        val holder = bind(adapter, position = 0)
        assertEquals("alpha.txt", holder.nameText.text.toString())
        assertNotNull(holder.descriptionText?.text)
        assertTrue(holder.descriptionText!!.text.isNotEmpty())
        assertNotNull(holder.iconImage.drawable)
        assertFalse(holder.itemLayout.isChecked)

        adapter.replaceSelectedFiles(fileItemSetOf(first))
        adapter.onBindViewHolder(holder, 0, listOf(Any()))
        assertTrue(holder.itemLayout.isChecked)
        assertTrue(holder.iconLayout.performClick())
        assertEquals(first, listener.selectedFile)
        assertEquals(false, listener.selected)

        val reloadedFirst = file("/items/alpha.txt", MimeType.TEXT_PLAIN, size = 32)
        adapter.replaceListAndIsSearching(listOf(second, reloadedFirst), isSearching = false)
        assertEquals(reloadedFirst, adapter.getItem(0))
        val reloadedHolder = bind(adapter, position = 0)
        assertTrue(reloadedHolder.itemLayout.isChecked)
    }

    @Test
    fun searchOrderPickModeAndGridBindingRespectSelectableFiles() {
        val adapter = adapter(FileViewType.GRID_SMALL)
        val image = file("/items/photo.jpg", MimeType.IMAGE_GIF)
        val text = file("/items/readme.txt", MimeType.TEXT_PLAIN)
        val directory = file("/items/folder", MimeType.DIRECTORY, isDirectory = true)
        adapter.pickOptions = PickOptions(
            PickOptions.Mode.OPEN_FILE,
            fileName = null,
            readOnly = true,
            mimeTypes = listOf(MimeType.IMAGE_ANY),
            localOnly = false,
            allowMultiple = false
        )
        adapter.replaceListAndIsSearching(listOf(text, directory, image), isSearching = true)
        assertEquals(listOf(text, directory, image), adapter.list)

        val textHolder = bind(adapter, position = 0)
        assertFalse(textHolder.itemLayout.isEnabled)
        val imageHolder = bind(adapter, position = 2)
        assertTrue(imageHolder.itemLayout.isEnabled)
        assertEquals("photo.\u200Bjpg", imageHolder.nameText.text.toString())
        assertEquals(2, imageHolder.nameText.maxLines)
        assertTrue(imageHolder.thumbnailOutlineView!!.isVisible)
        assertNotNull(imageHolder.iconImage.drawable)

        val directoryHolder = bind(adapter, position = 1)
        assertTrue(directoryHolder.itemLayout.isEnabled)
        assertTrue(directoryHolder.directoryThumbnailImage!!.isVisible)
        assertFalse(directoryHolder.itemLayout.isChecked)
        assertTrue(directoryHolder.itemLayout.performLongClick())
        assertEquals(null, listener.selectedFile)

        assertTrue(imageHolder.itemLayout.performLongClick())
        assertEquals(image, listener.selectedFile)
        assertEquals(true, listener.selected)
        assertEquals(1, listener.clearSelectedFilesCount)
        adapter.selectAllFiles()
        assertEquals(listOf(image), listener.selectedFiles)
        assertTrue(listener.selectedFilesSelected)

        adapter.replaceListAndIsSearching(listOf(text, directory, image), isSearching = false)
        assertEquals(listOf(directory, image, text), adapter.list)
    }

    @Test
    fun sortingOptionsUseTypeSizeAndModificationTime() {
        val jpeg = file("/items/z.jpg", MimeType.GENERIC, size = 8, modified = 10)
        val text = file("/items/a.txt", MimeType.GENERIC, size = 1, modified = 30)
        val smallerText = file("/items/b.txt", MimeType.GENERIC, size = 1, modified = 20)
        val files = listOf(text, jpeg, smallerText)

        assertEquals(
            listOf(jpeg, text, smallerText),
            files.sortedWith(sortBy(FileSortOptions.By.TYPE).createComparator())
        )
        assertEquals(
            listOf(text, smallerText, jpeg),
            files.sortedWith(sortBy(FileSortOptions.By.SIZE).createComparator())
        )
        assertEquals(
            listOf(text, smallerText, jpeg),
            files.sortedWith(
                sortBy(FileSortOptions.By.LAST_MODIFIED, FileSortOptions.Order.DESCENDING)
                    .createComparator()
            )
        )
    }

    @Test
    fun nameSortKeepsUnimportantNamesAfterOrdinaryNames() {
        val hidden = file("/items/.hidden.txt", MimeType.GENERIC)
        val marked = file("/items/#marked.txt", MimeType.GENERIC)
        val ordinary = file("/items/alpha.txt", MimeType.GENERIC)
        val sorted = listOf(hidden, marked, ordinary).sortedWith(
            sortBy(FileSortOptions.By.NAME).createComparator()
        )

        assertEquals(ordinary, sorted.first())
        assertTrue(sorted.drop(1).all { it.isNameUnimportant })
    }

    private fun adapter(viewType: FileViewType): FileListAdapter =
        FileListAdapter(listener).apply {
            this.viewType = viewType
            sortOptions = FileSortOptions(
                FileSortOptions.By.NAME,
                FileSortOptions.Order.ASCENDING,
                isDirectoriesFirst = true
            )
            // TruncateAt is not resolvable on the unit-test compile classpath, so set it reflectively.
            val truncateAt = Class.forName("android.text.TextUtils\$TruncateAt")
            FileListAdapter::class.java.getMethod("setNameEllipsize", truncateAt)
                .invoke(this, truncateAt.getField("END").get(null))
        }

    private fun sortBy(
        by: FileSortOptions.By,
        order: FileSortOptions.Order = FileSortOptions.Order.ASCENDING
    ) = FileSortOptions(by, order, isDirectoriesFirst = false)

    private fun bind(adapter: FileListAdapter, position: Int): FileListAdapter.ViewHolder {
        val context =
            ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_MaterialFiles)
        val parent = FrameLayout(context)
        val holder = adapter.onCreateViewHolder(parent, adapter.getItemViewType(position))
        adapter.onBindViewHolder(holder, position, emptyList())
        return holder
    }

    private fun file(
        path: String,
        mimeType: MimeType,
        isDirectory: Boolean = false,
        size: Long = 1,
        modified: Long = 0
    ): FileItem {
        val parsedPath = Paths.get(path)
        val attributes = object : BasicFileAttributes {
            override fun lastModifiedTime() = FileTime.fromMillis(modified)
            override fun lastAccessTime() = lastModifiedTime()
            override fun creationTime() = lastModifiedTime()
            override fun isRegularFile() = !isDirectory
            override fun isDirectory() = isDirectory
            override fun isSymbolicLink() = false
            override fun isOther() = false
            override fun size() = size
            override fun fileKey(): Any? = parsedPath.toString()
        }
        return FileItem(
            parsedPath,
            Collator.getInstance().getCollationKeyForFileName(parsedPath.fileName.toString()),
            attributes,
            null,
            null,
            false,
            mimeType
        )
    }

    private class RecordingListener : FileListAdapter.Listener {
        var selectedFile: FileItem? = null
        var selected: Boolean? = null
        var selectedFiles = emptyList<FileItem>()
        var selectedFilesSelected = false
        var clearSelectedFilesCount = 0

        override fun clearSelectedFiles() {
            ++clearSelectedFilesCount
        }
        override fun selectFile(file: FileItem, selected: Boolean) {
            selectedFile = file
            this.selected = selected
        }
        override fun selectFiles(files: FileItemSet, selected: Boolean) {
            selectedFiles = files.toList()
            selectedFilesSelected = selected
        }
        override fun openFile(file: FileItem) = Unit
        override fun openFileWith(file: FileItem) = Unit
        override fun cutFile(file: FileItem) = Unit
        override fun copyFile(file: FileItem) = Unit
        override fun transferFileTo(file: FileItem, copy: Boolean) = Unit
        override fun confirmDeleteFile(file: FileItem) = Unit
        override fun showFolderColorDialog(files: Collection<FileItem>) = Unit
        override fun showRenameFileDialog(file: FileItem) = Unit
        override fun extractFile(file: FileItem) = Unit
        override fun showCreateArchiveDialog(file: FileItem) = Unit
        override fun shareFile(file: FileItem) = Unit
        override fun copyPath(file: FileItem) = Unit
        override fun addBookmark(file: FileItem) = Unit
        override fun createShortcut(file: FileItem) = Unit
        override fun showPropertiesDialog(file: FileItem) = Unit
    }
}
