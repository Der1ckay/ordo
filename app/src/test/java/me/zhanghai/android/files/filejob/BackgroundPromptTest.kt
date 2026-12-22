/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import me.zhanghai.android.files.R
import me.zhanghai.android.files.testing.idleMainUntil
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/**
 * A job on the service's worker asks its question through a notification while the app is in the background; the
 * dialog opened from it answers, and the waiting job goes on with that answer.
 */
class BackgroundPromptTest : FileJobTestBase() {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private val notificationManager: NotificationManager
        get() = context.getSystemService(NotificationManager::class.java)

    private fun question(activity: Class<out Activity>): Pair<Notification, Intent> {
        var found: Pair<Notification, Intent>? = null
        idleMainUntil {
            found = shadowOf(notificationManager).allNotifications.firstNotNullOfOrNull { notification ->
                notification.contentIntent?.let { shadowOf(it).savedIntent }
                    ?.takeIf { it.component?.className == activity.name }
                    ?.let { notification to it }
            }
            found != null
        }
        return found!!
    }

    private fun <T : Activity> answer(activity: Class<T>, button: Int) {
        val (_, intent) = question(activity)
        Robolectric.buildActivity(activity, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(button).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun awaitIdle() = idleMainUntil { FileJobService.runningJobCount == 0 }

    @Test
    fun conflictAnsweredFromTheNotificationReplacesTheTarget() {
        val source = file("src/a.txt", "new")
        val target = dir("target")
        file("a.txt", "old", target)

        FileJobService.copy(listOf(source.path()), target.path(), context)
        val (notification, _) = question(FileJobConflictDialogActivity::class.java)
        assertEquals(
            string(R.string.file_job_replace_title_format, "a.txt"),
            notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
        answer(FileJobConflictDialogActivity::class.java, DialogInterface.BUTTON_POSITIVE)
        awaitIdle()

        assertEquals(mapOf("a.txt" to "new"), tree(target))
    }

    @Test
    fun errorAnsweredFromTheNotificationSkipsTheFile() {
        val locked = file("src/a.txt").apply {
            setReadable(false)
            assumeLocked(canRead())
        }
        val present = file("src/here.txt", "here")
        val target = dir("target")

        FileJobService.copy(listOf(locked.path(), present.path()), target.path(), context)
        // Skip is the negative button.
        answer(FileJobErrorDialogActivity::class.java, DialogInterface.BUTTON_NEGATIVE)
        awaitIdle()

        assertEquals(mapOf("here.txt" to "here"), tree(target))
    }
}
