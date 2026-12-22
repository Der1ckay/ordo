/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filelist

import android.os.AsyncTask
import java8.nio.file.Path
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItem
import me.zhanghai.android.files.provider.common.search
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import me.zhanghai.android.files.util.valueCompat
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

class SearchFileListLiveData(
    private val path: Path,
    private val query: String
) : CloseableLiveData<Stateful<List<FileItem>>>() {
    private var future: Future<Unit>? = null
    // A cancelled search ends with an InterruptedIOException; only the newest run may post its result.
    @Volatile
    private var generation = 0

    init {
        loadValue()
    }

    fun loadValue() {
        future?.cancel(true)
        val generation = ++this.generation
        value = Loading(emptyList())
        future = (AsyncTask.THREAD_POOL_EXECUTOR as ExecutorService).submit<Unit> {
            val fileList = mutableListOf<FileItem>()
            try {
                val searchContent = Settings.FILE_LIST_SEARCH_CONTENT.valueCompat
                val useRegex = Settings.FILE_LIST_SEARCH_REGEX.valueCompat
                val listener = { paths: List<Path> ->
                    for (path in paths) {
                        val fileItem = try {
                            path.loadFileItem()
                        } catch (e: IOException) {
                            e.printStackTrace()
                            // TODO: Support file without information.
                            continue
                        }
                        fileList.add(fileItem)
                    }
                    postValue(Loading(fileList.toList()))
                }
                if (searchContent || useRegex) {
                    ContentSearch(query, useRegex, searchContent)
                        .search(path, INTERVAL_MILLIS, listener)
                } else {
                    path.search(query, INTERVAL_MILLIS, listener)
                }
                if (generation == this.generation) {
                    postValue(Success(fileList))
                }
            } catch (e: Exception) {
                if (generation != this.generation) {
                    return@submit
                }
                // TODO: Retrieval of previous value is racy.
                postValue(Failure(valueCompat.value, e))
            }
        }
    }

    override fun close() {
        ++generation
        future?.cancel(true)
    }

    companion object {
        private const val INTERVAL_MILLIS = 500L
    }
}
