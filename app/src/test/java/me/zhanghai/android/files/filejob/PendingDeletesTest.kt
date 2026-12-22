/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filejob

import java8.nio.file.Path
import me.zhanghai.android.files.file.MimeType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

class PendingDeletesTest {
    private val originalPostToMain = PendingDeletes.postToMain
    private val events = mutableListOf<Boolean>()
    private val listener = PendingDeletes.Listener { finished -> events += finished }

    // Paths only need identity here.
    private fun path(name: String): Path = Proxy.newProxyInstance(
        Path::class.java.classLoader, arrayOf(Path::class.java)
    ) { proxy, method, args ->
        when (method.name) {
            "hashCode" -> name.hashCode()
            "equals" -> proxy === args[0]
            "toString" -> name
            else -> throw UnsupportedOperationException(method.name)
        }
    } as Path

    private val a = path("a")
    private val b = path("b")

    @Before
    fun setUp() {
        PendingDeletes.postToMain = { it.run() }
        PendingDeletes.addListener(listener)
    }

    @After
    fun tearDown() {
        PendingDeletes.removeListener(listener)
        PendingDeletes.postToMain = originalPostToMain
    }

    @Test
    fun `files are pending from start to finish of their job`() {
        val job = Any()
        PendingDeletes.start(job, listOf(a, b))
        assertEquals(setOf(a, b), PendingDeletes.paths)
        PendingDeletes.finish(job)
        assertEquals(emptySet<Path>(), PendingDeletes.paths)
        assertEquals(listOf(false, true), events)
    }

    @Test
    fun `a list loses exactly the pending files`() {
        val job = Any()
        PendingDeletes.start(job, listOf(a))
        assertEquals(listOf(b), listOf(a, b).withoutPendingDeletes { it })
        PendingDeletes.finish(job)
        assertEquals(listOf(a, b), listOf(a, b).withoutPendingDeletes { it })
    }

    @Test
    fun `a file stays pending while another job still holds it`() {
        val first = Any()
        val second = Any()
        PendingDeletes.start(first, listOf(a))
        PendingDeletes.start(second, listOf(a, b))
        PendingDeletes.finish(first)
        assertEquals(setOf(a, b), PendingDeletes.paths)
        PendingDeletes.finish(second)
        assertEquals(emptySet<Path>(), PendingDeletes.paths)
    }

    @Test
    fun `finishing twice or without a delete start does not repeat delete events`() {
        val job = Any()
        PendingDeletes.finish(Any())
        PendingDeletes.start(job, listOf(a))
        PendingDeletes.finish(job)
        PendingDeletes.finish(job)
        assertEquals(listOf(false, true), events)
    }

    @Test
    fun `a job that was not a delete still reports that it finished`() {
        val finished = mutableListOf<String>()
        val finishListener = PendingDeletes.FinishListener { finished += "any" }
        val deleteListener = PendingDeletes.Listener { done -> finished += "delete:$done" }
        PendingDeletes.addFinishListener(finishListener)
        PendingDeletes.addListener(deleteListener)
        try {
            val restore = Any()
            PendingDeletes.finish(restore)
            assertEquals(listOf("any"), finished)
            val delete = Any()
            PendingDeletes.start(delete, listOf(a))
            finished.clear()
            PendingDeletes.finish(delete)
            assertEquals(listOf("delete:true", "any"), finished)
        } finally {
            PendingDeletes.removeFinishListener(finishListener)
            PendingDeletes.removeListener(deleteListener)
        }
    }

    @Test
    fun `cancellation and worker finally notify once for delete and other jobs`() {
        val posted = mutableListOf<Runnable>()
        PendingDeletes.postToMain = { posted += it }
        val finished = mutableListOf<Boolean>()
        val finishListener = PendingDeletes.FinishListener { finished += it }
        PendingDeletes.addFinishListener(finishListener)
        try {
            val delete = Any()
            val other = Any()
            PendingDeletes.start(delete, listOf(a))
            for (job in listOf(delete, other)) {
                PendingDeletes.finish(job)
                PendingDeletes.finish(job)
            }
            assertEquals(emptyList<Boolean>(), finished)
            posted.toList().forEach { it.run() }
            posted.clear()
            assertEquals(listOf(true, true), finished)
            assertEquals(listOf(false, true), events)
            assertEquals(emptySet<Path>(), PendingDeletes.paths)
            PendingDeletes.finish(delete)
            PendingDeletes.finish(other)
            posted.forEach { it.run() }
            assertEquals(listOf(true, true), finished)
        } finally {
            PendingDeletes.removeFinishListener(finishListener)
        }
    }

    @Test
    fun `opening a file reports completion once without requesting a recent refresh`() {
        val finished = mutableListOf<Boolean>()
        val finishListener = PendingDeletes.FinishListener { finished += it }
        PendingDeletes.addFinishListener(finishListener)
        try {
            val job = OpenFileJob(a, MimeType.ANY, false)
            PendingDeletes.finish(job)
            PendingDeletes.finish(job)
            assertEquals(listOf(false), finished)
        } finally {
            PendingDeletes.removeFinishListener(finishListener)
        }
    }
}
