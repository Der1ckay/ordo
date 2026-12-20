/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.util

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import me.zhanghai.android.files.home.OnboardingActivity
import me.zhanghai.android.files.viewer.video.sound.VideoDelayStore
import me.zhanghai.android.files.viewer.video.picture.PictureAdjustStore
import me.zhanghai.android.files.viewer.video.subtitles.SubtitleChoice
import me.zhanghai.android.files.viewer.video.subtitles.SubtitleStore
import org.junit.Assert.*
import org.junit.Test

class StartupPreferencesTest {
    /** Opening and loading are deliberately separate, as in Android's asynchronous SharedPreferences XML load. */
    private class Preferences(val values: MutableMap<String, Any> = mutableMapOf(), val load: () -> Unit = {}) {
        private var loaded = false
        val prefs: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            if (method.name == "getAll") {
                if (!loaded) load()
                loaded = true
                values.toMap()
            } else {
                check(loaded) { "A getter/editor reached the caller before the XML finished loading" }
                when (method.name) {
                    "getString", "getBoolean" -> values[args[0] as String] ?: args[1]
                    "contains" -> values.containsKey(args[0] as String)
                    "edit" -> editor()
                    else -> error(method.name)
                }
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val changes = mutableMapOf<String, Any?>()
            var clear = false
            return Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader, arrayOf(SharedPreferences.Editor::class.java)
            ) { proxy, method, args ->
                when (method.name) {
                    "putString" -> { changes[args[0] as String] = args[1]; proxy }
                    "remove" -> { changes[args[0] as String] = null; proxy }
                    "clear" -> { clear = true; proxy }
                    "apply" -> {
                        if (clear) values.clear()
                        changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                        null
                    }
                    else -> error(method.name)
                }
            } as SharedPreferences.Editor
        }
    }

    @Test
    fun openingAndLoadingRunOffTheCallerAndReturnTheSameLoadedInstance() = runBlocking {
        val caller = Thread.currentThread()
        val preferences = Preferences { assertNotSame(caller, Thread.currentThread()) }
        val loaded = loadPreferences {
            assertNotSame(caller, Thread.currentThread())
            preferences.prefs
        }
        assertSame(preferences.prefs, loaded)
        assertEquals(false, loaded.getBoolean("missing", false))
    }

    @Test
    fun destroyingTheScreenWhileLoadingNeverPublishesTheResult() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val preferences = Preferences {
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
        }
        var published = false
        val job = CoroutineScope(Dispatchers.Default).launch {
            loadPreferences { preferences.prefs }
            published = true
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            job.cancel()
        } finally {
            release.countDown()
            job.cancelAndJoin()
        }
        assertFalse(published)
    }

    @Test
    fun onboardingWaitsForThePersistedFlagAndDefaultsToFirstRun() = runBlocking {
        val caller = Thread.currentThread()
        for (done in listOf(null, false, true)) {
            val preferences = Preferences {
                assertNotSame(caller, Thread.currentThread())
            }
            if (done != null) preferences.values["done"] = done
            assertEquals(done == true, OnboardingActivity.isDone { preferences.prefs })
        }
    }

    @Test
    fun delayIsLoadedBeforeUseAndEditsAreImmediatelyVisiblePerDevice() = runBlocking {
        val caller = Thread.currentThread()
        val preferences = Preferences(mutableMapOf("speaker" to "50:1", "headphones" to "-100:2")) {
            assertNotSame(caller, Thread.currentThread())
        }
        val store = VideoDelayStore.load {
            assertNotSame(caller, Thread.currentThread())
            preferences.prefs
        }
        assertEquals(50, store.read("speaker"))
        assertEquals(-100, store.read("headphones"))
        assertNull(store.read("new output"))
        store.write("new output", 200, 3)
        assertEquals(200, store.read("new output"))
        store.write("speaker", 150, 3)
        assertEquals(150, store.read("speaker"))
        assertEquals(-100, store.read("headphones"))
        store.write("speaker", 0, 4)
        assertNull(store.read("speaker"))
        assertFalse(preferences.values.containsKey("speaker"))
        val reopened = VideoDelayStore.load { preferences.prefs }
        assertNull(reopened.read("speaker"))
        assertEquals(-100, reopened.read("headphones"))
    }

    @Test
    fun subtitleChoiceIsLoadedOffTheCallerBeforeFirstUse() = runBlocking {
        val caller = Thread.currentThread()
        val entry = SubtitleStore.Entry(SubtitleChoice.Off, delayMs = 250)
        val preferences = Preferences(mutableMapOf("film|movie" to SubtitleStore.encode(entry, 1))) {
            assertNotSame(caller, Thread.currentThread())
        }
        val store = SubtitleStore.load {
            assertNotSame(caller, Thread.currentThread())
            preferences.prefs
        }
        assertEquals(entry, store.read("movie"))
    }

    @Test
    fun pictureAdjustmentsAreLoadedOffTheCallerBeforeClearing() = runBlocking {
        val caller = Thread.currentThread()
        val preferences = Preferences(mutableMapOf("film|movie" to "1,0,0,0,0,\u001e1")) {
            assertNotSame(caller, Thread.currentThread())
        }
        val store = PictureAdjustStore.load {
            assertNotSame(caller, Thread.currentThread())
            preferences.prefs
        }
        store.clear()
        assertTrue(preferences.values.isEmpty())
    }
}
