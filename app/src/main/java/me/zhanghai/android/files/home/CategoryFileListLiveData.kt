/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import me.zhanghai.android.files.app.application
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.file.loadFileItems
import me.zhanghai.android.files.file.showsSameAs
import me.zhanghai.android.files.filejob.PendingDeletes
import me.zhanghai.android.files.filejob.withoutPendingDeletes
import me.zhanghai.android.files.util.CloseableLiveData
import me.zhanghai.android.files.util.Failure
import me.zhanghai.android.files.util.Loading
import me.zhanghai.android.files.util.Stateful
import me.zhanghai.android.files.util.Success
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

class CategoryFileListLiveData(
    private val category: HomeCategory,
    private val query: String
) : CloseableLiveData<Stateful<List<FileItem>>>() {
    private var future: Future<Unit>? = null
    private val handler = Handler(Looper.getMainLooper())
    private var pendingSince = 0L
    private val reload = Runnable {
        pendingSince = 0
        loadValue(quiet = true)
    }

    // A delete of thousands of files changes MediaStore thousands of times. Reload once things are quiet for a
    // moment instead of once per change (that ran reloads in parallel until memory ran out), but after
    // MAX_WAIT_MILLIS at the latest: MediaStore keeps changing long after the files are gone, and the list must
    // not show deleted files all that time.
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            val now = SystemClock.uptimeMillis()
            if (pendingSince == 0L) pendingSince = now
            handler.removeCallbacks(reload)
            handler.postDelayed(reload, if (now - pendingSince >= MAX_WAIT_MILLIS) 0 else RELOAD_DELAY_MILLIS)
        }
    }

    // What was loaded, before the files of running delete jobs are left out. Kept so that a file whose delete failed
    // can show again even if the reload after the job fails too.
    @Volatile
    private var loaded: Stateful<List<FileItem>>? = null

    // A confirmed delete leaves the list at once; when the job is done, the files on disk decide what shows.
    private val pendingDeletesListener = PendingDeletes.Listener { finished ->
        val loaded = loaded
        if (finished) {
            // Not the loaded list again: it still holds the deleted files and would flash them back in. The reload
            // must reach the list even if it finds nothing new: a file whose delete failed is hidden until then.
            mustPostNextLoad = true
            loadValue(quiet = true)
        } else if (loaded != null && loaded.withoutPendingDeletes { it.path }.value?.size != value?.value?.size) {
            value = loaded
        }
    }

    @Volatile
    private var mustPostNextLoad = false

    // Every value passes here on the main thread, also a load that finished just before a delete was confirmed.
    override fun setValue(value: Stateful<List<FileItem>>?) {
        loaded = value
        if (value is Success) {
            mustPostNextLoad = false
        }
        super.setValue(value?.withoutPendingDeletes { it.path })
    }

    init {
        application.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri("external"), true, observer
        )
        PendingDeletes.addListener(pendingDeletesListener)
        loadValue()
    }

    /** [quiet]: reload behind the list that is showing, without a loading state: nobody asked for this reload. */
    fun loadValue(quiet: Boolean = false) {
        future?.cancel(true)
        if (!(quiet && value is Success)) {
            value = Loading(loaded?.value)
        }
        future = executor.submit<Unit> {
            val result = try {
                val files = HomeRepository(application).loadCategoryPaths(category, query).loadFileItems()
                Success(files)
            } catch (_: InterruptedException) {
                // A newer load replaced this one: nobody will see this result.
                return@submit
            } catch (exception: Exception) {
                Failure(loaded?.value, exception)
            }
            // Most reloads find what is already showing (MediaStore and folders report changes that change no item):
            // then there is nothing to sort, compare and draw again.
            val showing = loaded
            if (result is Success && showing is Success && !mustPostNextLoad && result.value.showsSameAs(showing.value)) {
                return@submit
            }
            postValue(result)
        }
    }

    override fun close() {
        application.contentResolver.unregisterContentObserver(observer)
        PendingDeletes.removeListener(pendingDeletesListener)
        handler.removeCallbacks(reload)
        future?.cancel(true)
    }

    private companion object {
        const val RELOAD_DELAY_MILLIS = 800L
        const val MAX_WAIT_MILLIS = 2_000L

        // One load at a time for all category lists.
        val executor: ExecutorService = Executors.newSingleThreadExecutor()
    }
}
