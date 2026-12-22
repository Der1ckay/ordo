/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import androidx.core.content.res.ResourcesCompat
import java8.nio.file.Path
import me.zhanghai.android.files.R
import me.zhanghai.android.files.filelist.FileSortOptions
import me.zhanghai.android.files.filelist.FileViewType

object PathSettings {
    private const val NAME_SUFFIX = "path"

    /**
     * The key under which a list keeps its own view and sorting. A category or an AI result list sits on the
     * default folder's path, so without a key of its own it would share that folder's "this folder only" choice.
     */
    fun keyFor(path: Path, virtualListName: String?): String =
        if (virtualListName != null) "virtual:$virtualListName" else path.toString()

    @Suppress("UNCHECKED_CAST")
    fun getFileListViewType(key: String): SettingLiveData<FileViewType?> =
        EnumSettingLiveData(
            NAME_SUFFIX, R.string.pref_key_file_list_view_type, key,
            ResourcesCompat.ID_NULL, FileViewType::class.java
        ) as SettingLiveData<FileViewType?>

    fun getFileListSortOptions(key: String): SettingLiveData<FileSortOptions?> =
        ParcelValueSettingLiveData(
            NAME_SUFFIX, R.string.pref_key_file_list_sort_options, key, null
        )
}
