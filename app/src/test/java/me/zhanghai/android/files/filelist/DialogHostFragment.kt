/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.filelist

import android.os.Parcel
import android.os.Parcelable
import androidx.fragment.app.Fragment
import java8.nio.file.attribute.BasicFileAttributes
import java8.nio.file.attribute.FileTime
import java8.nio.file.Paths
import java.text.Collator
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.asMimeType

/** Stand-in for FileListFragment: the parent that every dialog of the list reports its answer to. */
class DialogHostFragment :
    Fragment(),
    ConfirmReplaceFileDialogFragment.Listener,
    OpenApkDialogFragment.Listener,
    ShowRequestStoragePermissionRationaleDialogFragment.Listener,
    ShowRequestStoragePermissionInSettingsRationaleDialogFragment.Listener,
    ShowRequestNotificationPermissionRationaleDialogFragment.Listener,
    ShowRequestNotificationPermissionInSettingsRationaleDialogFragment.Listener,
    ShowRequestAllFilesAccessRationaleDialogFragment.Listener {

    override fun replaceFile(file: FileItem) { calls += "replace:${file.path}" }
    override fun installApk(file: FileItem) { calls += "install:${file.path}" }
    override fun viewApk(file: FileItem) { calls += "view:${file.path}" }
    override fun onShowRequestStoragePermissionRationaleResult(shouldRequest: Boolean) {
        calls += "storage:$shouldRequest"
    }
    override fun onShowRequestStoragePermissionInSettingsRationaleResult(shouldRequest: Boolean) {
        calls += "storageSettings:$shouldRequest"
    }
    override fun onShowRequestNotificationPermissionRationaleResult(shouldRequest: Boolean) {
        calls += "notification:$shouldRequest"
    }
    override fun onShowRequestNotificationPermissionInSettingsRationaleResult(shouldRequest: Boolean) {
        calls += "notificationSettings:$shouldRequest"
    }
    override fun onShowRequestAllFilesAccessRationaleResult(shouldRequest: Boolean) {
        calls += "allFiles:$shouldRequest"
    }

    companion object {
        /** Static, so the answers of a dialog that was restored after a rotation land in the same list. */
        val calls = mutableListOf<String>()
    }
}

/** Plain file attributes that survive the parcel round trip FileItem goes through in fragment arguments. */
class FakeFileAttributes(private val directory: Boolean = false) : BasicFileAttributes, Parcelable {
    override fun lastModifiedTime(): FileTime = FileTime.fromMillis(0)
    override fun lastAccessTime(): FileTime = FileTime.fromMillis(0)
    override fun creationTime(): FileTime = FileTime.fromMillis(0)
    override fun isRegularFile(): Boolean = !directory
    override fun isDirectory(): Boolean = directory
    override fun isSymbolicLink(): Boolean = false
    override fun isOther(): Boolean = false
    override fun size(): Long = 1
    override fun fileKey(): Any? = null
    override fun describeContents(): Int = 0
    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeInt(if (directory) 1 else 0)
    }

    companion object {
        @JvmField
        val CREATOR = object : Parcelable.Creator<FakeFileAttributes> {
            override fun createFromParcel(source: Parcel) = FakeFileAttributes(source.readInt() == 1)
            override fun newArray(size: Int): Array<FakeFileAttributes?> = arrayOfNulls(size)
        }
    }
}

/** A FileItem on a Linux path without touching the disk. */
fun fakeFileItem(
    path: String,
    mimeType: String = "application/octet-stream",
    directory: Boolean = false
): FileItem {
    val p = Paths.get(path)
    return FileItem(
        p, Collator.getInstance().getCollationKeyForFileName(path.substringAfterLast('/')),
        FakeFileAttributes(directory), null, null, false, mimeType.asMimeType()
    )
}
