/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.app

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Process
import java.io.File
import kotlin.concurrent.thread

/**
 * Debug builds only, and only active in a JaCoCo-instrumented build (-PdeviceCoverage, utils/device-coverage.sh).
 * Every second it writes this process's execution data to files/coverage/<pid>-<start>.ec. Writing all the time
 * instead of on request keeps the data when Maestro's launchApp or a monkey run kills the process; at most the last
 * second is lost. A plain debug build has no JaCoCo runtime, so this does nothing there.
 */
class CoverageDumpProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val agent = try {
            Class.forName("org.jacoco.agent.rt.RT").getMethod("getAgent").invoke(null)
        } catch (e: ReflectiveOperationException) {
            return true
        }
        val getExecutionData =
            Class.forName("org.jacoco.agent.rt.IAgent").getMethod("getExecutionData", Boolean::class.java)
        val context = context!!
        val name = "${Process.myPid()}-${System.currentTimeMillis()}"
        // filesDir and mkdirs read the disk: off the main thread, or StrictMode flags every suite in a coverage run
        thread(isDaemon = true, name = "coverage-dump") {
            val dir = File(context.filesDir, "coverage").apply { mkdirs() }
            val tmp = File(dir, "$name.tmp")
            while (true) {
                Thread.sleep(1000)
                tmp.writeBytes(getExecutionData.invoke(agent, false) as ByteArray)
                // rename is atomic, so a kill mid-write never leaves a broken .ec
                tmp.renameTo(File(dir, "$name.ec"))
            }
        }
        return true
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?,
        sortOrder: String?
    ) = null

    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
