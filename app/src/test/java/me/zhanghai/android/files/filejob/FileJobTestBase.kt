/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java.io.File
import java8.nio.file.Path
import me.zhanghai.android.files.file.FileItem
import me.zhanghai.android.files.testing.useRobolectricApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowToast

/** A question the job asked, by its dialog title (errors) or by the source file's name (conflicts). */
internal class ScriptedPrompts : FileJobPrompts {
    val errors = mutableListOf<String>()
    val conflicts = mutableListOf<String>()
    var onError: (title: String, message: String) -> ErrorResult = { title, message ->
        fail("Unexpected error prompt: $title / $message")
        throw AssertionError()
    }
    var onConflict: (source: FileItem, target: FileItem) -> ConflictResult = { source, _ ->
        fail("Unexpected conflict prompt for ${source.path}")
        throw AssertionError()
    }

    override fun error(
        title: CharSequence,
        message: CharSequence,
        positiveButtonText: CharSequence?,
        negativeButtonText: CharSequence?,
        neutralButtonText: CharSequence?
    ): ErrorResult {
        errors += title.toString()
        return onError(title.toString(), message.toString())
    }

    override fun conflict(sourceFile: FileItem, targetFile: FileItem, type: CopyMoveType): ConflictResult {
        conflicts += sourceFile.path.fileName.toString()
        return onConflict(sourceFile, targetFile)
    }

    fun answerErrors(action: FileJobErrorAction, all: Boolean = false) {
        onError = { _, _ -> ErrorResult(action, all) }
    }

    fun answerConflicts(action: FileJobConflictAction, all: Boolean = false, name: String? = null) {
        onConflict = { _, _ -> ConflictResult(action, name, all) }
    }
}

/**
 * Runs file jobs the way FileJobService does, but on the test thread and against real temporary folders, with the
 * questions a job asks answered by [ScriptedPrompts].
 */
@RunWith(RobolectricTestRunner::class)
abstract class FileJobTestBase {
    @get:Rule
    val folder = TemporaryFolder()

    internal val fs = NioTestFileSystem()

    internal lateinit var controller: ServiceController<FileJobService>

    @Before
    fun startService() {
        useRobolectricApplication()
        controller = Robolectric.buildService(FileJobService::class.java).create()
        ShadowToast.reset()
    }

    @After
    fun stopService() {
        controller.destroy()
        // A cancelled job may leave the interrupt flag for the next test.
        Thread.interrupted()
        // chmod'ed folders must be deletable by the rule.
        folder.root.walkTopDown().forEach { it.setReadable(true); it.setWritable(true); it.setExecutable(true) }
    }

    /** Runs [this] job to its end; returns the toast an unexpected exception would show, or null. */
    internal fun FileJob.runJob(prompts: ScriptedPrompts = ScriptedPrompts()): String? {
        this.prompts = prompts
        runOn(controller.get())
        return ShadowToast.getTextOfLatestToast()
    }

    internal fun FileJob.runJobOk(prompts: ScriptedPrompts = ScriptedPrompts()): ScriptedPrompts {
        assertEquals(null, runJob(prompts))
        return prompts
    }

    internal fun File.path(): Path = fs.path(this)

    internal fun dir(name: String, parent: File = folder.root): File = File(parent, name).apply { mkdirs() }

    internal fun file(name: String, content: String = name, parent: File = folder.root): File =
        File(parent, name).apply {
            parentFile!!.mkdirs()
            writeText(content)
        }

    /** Every file and folder under [root], relative, with a file's content ("/" for a folder). */
    internal fun tree(root: File): Map<String, String> =
        root.walkTopDown().filter { it != root }.associate {
            it.relativeTo(root).path to if (it.isDirectory) "/" else it.readText()
        }

    /** Root ignores file modes: [stillAllowed] is the access that a chmod should have taken away. */
    internal fun assumeLocked(stillAllowed: Boolean) {
        assumeFalse("Permissions are not enforced (running as root)", stillAllowed)
    }
}
