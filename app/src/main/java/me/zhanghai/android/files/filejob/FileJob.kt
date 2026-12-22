/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filejob

import me.zhanghai.android.files.util.showToast
import java.io.IOException
import java.io.InterruptedIOException
import java.util.Random
import java.util.concurrent.atomic.AtomicBoolean

abstract class FileJob {
    val id = Random().nextInt()

    /**
     * Runs once, after [run] returns or after a cancel that happens before the task starts.
     * [FileJobService] lets only the [claimCleanup] winner call it, so a cache file is not
     * deleted while the job is still reading it.
     */
    internal var onFinished: (() -> Unit)? = null

    private val cleanupClaimed = AtomicBoolean()
    private val finishedNotified = AtomicBoolean()

    /** Test seam: null in the app, where a dialog asks the user and the job waits for the answer. */
    internal var prompts: FileJobPrompts? = null

    internal lateinit var service: FileJobService
        private set

    /** First caller wins. A cancel and the job itself both try. */
    internal fun claimCleanup(): Boolean = cleanupClaimed.compareAndSet(false, true)

    internal fun notifyFinished() {
        if (!finishedNotified.compareAndSet(false, true)) return
        onFinished?.invoke()
    }

    fun runOn(service: FileJobService) {
        this.service = service
        try {
            run()
            me.zhanghai.android.files.about.RateOrdo.recordSuccess(service)
            // TODO: Toast
        } catch (e: InterruptedIOException) {
            // TODO
            e.printStackTrace()
        } catch (e: Exception) {
            e.printStackTrace()
            service.showToast(e.toString())
        } finally {
            service.notificationManager.cancel(id)
        }
    }

    @Throws(IOException::class)
    protected abstract fun run()
}
