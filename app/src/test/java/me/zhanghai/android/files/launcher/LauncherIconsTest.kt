/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.launcher

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.content.pm.ShortcutManager
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import io.mockk.every
import io.mockk.mockk
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.defaultSharedPreferences
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.ftpserver.FtpServerActivity
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.viewer.audio.MusicLauncherActivity
import me.zhanghai.android.files.viewer.video.VideoLauncherActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * What the user sees on the home screen after the switches in Settings > Launcher icons, through the real component
 * state of Robolectric's package manager: which aliases are on, which colour, and when Ordo's own icon changes.
 */
@RunWith(RobolectricTestRunner::class)
class LauncherIconsTest {
    private lateinit var context: Context
    private val home = IconAliases.HOME
    private val music = BuiltInApp.MUSIC.aliasPrefix!!
    private val video = BuiltInApp.VIDEO.aliasPrefix!!

    @Before
    fun setUp() {
        useRobolectricApplication()
        context = RuntimeEnvironment.getApplication()
        // The preferences object lives as long as the sandbox: start every test without a chosen colour.
        defaultSharedPreferences.edit {
            defaultSharedPreferences.all.keys.filter { it.startsWith("launcher_color_") }.forEach { remove(it) }
        }
    }

    @After
    fun tearDown() {
        // A colour still waiting for the background would leak into the next test of the sandbox.
        goToBackground()
    }

    /** Ordo leaves the screen: ProcessLifecycleOwner reports ON_STOP. */
    private fun goToBackground() {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
        lifecycle.currentState = Lifecycle.State.RESUMED
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }

    private fun enabledAliases(prefix: String): List<String> =
        IconColor.entries.map { IconAliases.name(prefix, it) }.filter {
            BuiltInApp.isEnabled(
                context.packageManager.getComponentEnabledSetting(ComponentName(context, it)),
                IconAliases.enabledByDefault(it)
            )
        }

    @Test
    fun afterInstallingOnlyOrdosBlueIconIsOnAndEveryBuiltInAppIsOff() {
        assertEquals(IconColor.BLUE, LauncherIcons.color(context, home))
        assertEquals(listOf("$home${IconColor.BLUE.aliasSuffix}"), enabledAliases(home))
        for (app in BuiltInApp.entries) {
            assertFalse(app.name, LauncherIcons.isEnabled(context, app))
            app.aliasPrefix?.let {
                assertNull(LauncherIcons.color(context, it))
                assertEquals(IconColor.BLUE, LauncherIcons.chosenColor(context, it))
            }
        }
        assertFalse(LauncherIcons.isPending(home))
    }

    @Test
    fun switchingAnAppOnAndOffShowsExactlyOneIconAndThenNone() {
        assertTrue(LauncherIcons.setEnabled(context, BuiltInApp.MUSIC, true))
        assertTrue(LauncherIcons.isEnabled(context, BuiltInApp.MUSIC))
        assertEquals(listOf(IconAliases.name(music, IconColor.BLUE)), enabledAliases(music))
        // The other apps stay as they were.
        assertFalse(LauncherIcons.isEnabled(context, BuiltInApp.VIDEO))

        assertTrue(LauncherIcons.setEnabled(context, BuiltInApp.MUSIC, false))
        assertFalse(LauncherIcons.isEnabled(context, BuiltInApp.MUSIC))
        assertEquals(emptyList<String>(), enabledAliases(music))
    }

    @Test
    fun aColourChosenWhileTheIconIsOffIsUsedWhenItIsSwitchedOn() {
        assertTrue(LauncherIcons.setColor(context, video, IconColor.AMBER))
        // Choosing a colour never puts an icon on the home screen by itself.
        assertEquals(emptyList<String>(), enabledAliases(video))
        assertEquals(IconColor.AMBER, LauncherIcons.chosenColor(context, video))

        assertTrue(LauncherIcons.setEnabled(context, BuiltInApp.VIDEO, true))
        assertEquals(listOf(IconAliases.name(video, IconColor.AMBER)), enabledAliases(video))

        // Off and on again: the colour is remembered.
        LauncherIcons.setEnabled(context, BuiltInApp.VIDEO, false)
        assertEquals(IconColor.AMBER, LauncherIcons.chosenColor(context, video))
        LauncherIcons.setEnabled(context, BuiltInApp.VIDEO, true)
        assertEquals(IconColor.AMBER, LauncherIcons.color(context, video))
    }

    @Test
    fun aBuiltInAppChangesItsColourAtOnce() {
        LauncherIcons.setEnabled(context, BuiltInApp.MUSIC, true)
        assertTrue(LauncherIcons.setColor(context, music, IconColor.PINK))
        assertFalse(LauncherIcons.isPending(music))
        assertEquals(listOf(IconAliases.name(music, IconColor.PINK)), enabledAliases(music))
        assertTrue(LauncherIcons.setColor(context, music, IconColor.GRAPHITE))
        assertEquals(listOf(IconAliases.name(music, IconColor.GRAPHITE)), enabledAliases(music))
    }

    @Test
    fun ordosOwnIconChangesOnlyOnceOrdoIsInTheBackground() {
        assertTrue(LauncherIcons.setColor(context, home, IconColor.GREEN))
        // Disabling the alias that started Ordo would close Ordo's task on One UI: blue stays for now.
        assertEquals(listOf(IconAliases.name(home, IconColor.BLUE)), enabledAliases(home))
        assertTrue(LauncherIcons.isPending(home))
        assertEquals(IconColor.GREEN, LauncherIcons.chosenColor(context, home))
        // Changing the mind before leaving: only the last choice counts.
        assertTrue(LauncherIcons.setColor(context, home, IconColor.VIOLET))
        assertEquals(IconColor.VIOLET, LauncherIcons.chosenColor(context, home))

        goToBackground()

        assertFalse(LauncherIcons.isPending(home))
        assertEquals(listOf(IconAliases.name(home, IconColor.VIOLET)), enabledAliases(home))
        assertEquals(IconColor.VIOLET, LauncherIcons.chosenColor(context, home))
        // The long-press entries moved to the new alias with it.
        val shortcuts = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts
        assertTrue(shortcuts.isNotEmpty())
        assertTrue(shortcuts.all { it.activity == ComponentName(context, IconAliases.name(home, IconColor.VIOLET)) })
    }

    @Test
    fun aColourSavedButNeverAppliedIsAppliedAtTheNextBackground() {
        // Ordo was killed while green was waiting: the preference says green, the home screen still shows blue.
        defaultSharedPreferences.edit { putString("launcher_color_Home", IconColor.GREEN.name) }
        LauncherIcons.reconcile(context)
        assertTrue(LauncherIcons.isPending(home))
        assertEquals(listOf(IconAliases.name(home, IconColor.BLUE)), enabledAliases(home))

        goToBackground()

        assertEquals(listOf(IconAliases.name(home, IconColor.GREEN)), enabledAliases(home))
    }

    @Test
    fun reconcileLeavesTheIconAloneWhenNothingWasChosenOrItMatches() {
        LauncherIcons.reconcile(context)
        assertFalse(LauncherIcons.isPending(home))
        defaultSharedPreferences.edit { putString("launcher_color_Home", IconColor.BLUE.name) }
        LauncherIcons.reconcile(context)
        assertFalse(LauncherIcons.isPending(home))
        // A value from an older or newer version that names no colour is ignored, not a crash.
        defaultSharedPreferences.edit { putString("launcher_color_Home", "MAGENTA") }
        LauncherIcons.reconcile(context)
        assertFalse(LauncherIcons.isPending(home))
        assertEquals(IconColor.BLUE, LauncherIcons.chosenColor(context, home))
    }

    @Test
    fun appsWithoutAnIconCannotBeSwitchedOn() {
        for (app in BuiltInApp.entries.filter { !it.isAvailable }) {
            assertFalse(app.name, LauncherIcons.setEnabled(context, app, true))
            assertFalse(app.name, LauncherIcons.isEnabled(context, app))
        }
    }

    @Test
    fun whenTheSystemRefusesTheSwitchTheCallerIsToldAndNothingCrashes() {
        val musicBlue = IconAliases.name(music, IconColor.BLUE)
        // Music in blue is on; every switch is refused (a work profile or an OEM policy).
        val refusing = mockk<PackageManager> {
            every { getComponentEnabledSetting(any()) } answers {
                if (firstArg<ComponentName>().className == musicBlue) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                }
            }
            every { setComponentEnabledSetting(any(), any(), any()) } throws SecurityException("not allowed")
        }
        val refusingContext = object : ContextWrapper(context) {
            override fun getPackageManager(): PackageManager = refusing
        }
        assertFalse(LauncherIcons.setColor(refusingContext, music, IconColor.RED))
        assertFalse(LauncherIcons.setEnabled(refusingContext, BuiltInApp.MUSIC, false))
        assertFalse(LauncherIcons.setEnabled(refusingContext, BuiltInApp.VIDEO, true))
    }

    @Test
    fun everyPreviewIsARealIconAndUnknownIconsHaveNone() {
        for (prefix in listOf(home) + BuiltInApp.available.map { it.aliasPrefix!! }) {
            for (color in IconColor.entries) {
                assertNotNull("$prefix $color", LauncherIcons.icon(context, prefix, color))
            }
        }
        assertNull(LauncherIcons.icon(context, "me.zhanghai.android.files.launcher.Pdf", IconColor.BLUE))
    }

    @Test
    fun theLongPressEntriesOpenMusicVideosDownloadsAndTheFtpServer() {
        LauncherShortcuts.publish(context)
        // Robolectric keeps dynamic shortcuts in a map, so they are compared by id, not in order.
        val shortcuts = context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.associateBy { it.id }
        val expected = mapOf(
            "music" to (R.string.launcher_music_label to MusicLauncherActivity::class.java),
            "video" to (R.string.launcher_video_label to VideoLauncherActivity::class.java),
            "downloads" to (R.string.shortcut_downloads_title to FileListActivity::class.java),
            "ftp_server" to (R.string.shortcut_ftp_server_title to FtpServerActivity::class.java)
        )
        assertEquals(expected.keys, shortcuts.keys)
        for ((id, entry) in expected) {
            val shortcut = shortcuts.getValue(id)
            assertEquals(id, context.getString(entry.first), shortcut.shortLabel.toString())
            assertEquals(id, entry.second.name, shortcut.intent!!.component!!.className)
            assertEquals(id, ComponentName(context, IconAliases.name(home, IconColor.BLUE)), shortcut.activity)
        }
        assertEquals(
            "me.zhanghai.android.files.intent.action.VIEW_DOWNLOADS", shortcuts.getValue("downloads").intent!!.action
        )
    }

    @Test
    fun aLauncherWithFewerSlotsGetsTheFirstEntries() {
        shadowOf(context.getSystemService(ShortcutManager::class.java)).setMaxShortcutCountPerActivity(2)
        LauncherShortcuts.publish(context)
        assertEquals(
            setOf("music", "video"),
            context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.map { it.id }.toSet()
        )
    }

    @Test
    fun withoutAnyOrdoIconThereIsNothingToAttachEntriesTo() {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, IconAliases.name(home, IconColor.BLUE)),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
        )
        LauncherShortcuts.publish(context)
        assertEquals(0, context.getSystemService(ShortcutManager::class.java).dynamicShortcuts.size)
    }
}
