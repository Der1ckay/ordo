/* Copyright (c) 2026 Ordo contributors; SPDX-License-Identifier: GPL-3.0-or-later */
package me.zhanghai.android.files.viewer.audio

import android.graphics.Color
import android.graphics.Typeface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.RecyclerView
import java.time.Duration
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.testing.useRobolectricApplication
import me.zhanghai.android.files.viewer.audio.lyrics.Lyrics
import me.zhanghai.android.files.viewer.audio.lyrics.LyricsSource
import me.zhanghai.android.files.viewer.audio.lyrics.parseLrc
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController

/**
 * The lyrics layer of the music player: synced lines with the playing one emphasised, a long press (or TalkBack's
 * action) that jumps there, plain text that reads evenly, and the header and play button.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerLyricsViewTest {
    private lateinit var controller: ActivityController<AppCompatActivity>
    private lateinit var view: PlayerLyricsView
    private val events = mutableListOf<String>()

    @Before
    fun setUp() {
        useRobolectricApplication()
        Settings.MOTION.putValue("off")
        shadowOf(Looper.getMainLooper()).idle()
        controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        controller.get().setTheme(R.style.Theme_MaterialFiles)
        controller.setup()
        view = PlayerLyricsView(controller.get(), { events += "seek $it" }, { events += "close" }, { events += "play" })
        controller.get().setContentView(view)
        layOut()
    }

    @After
    fun tearDown() {
        Settings.MOTION.putValue("full")
        controller.pause().stop().destroy()
    }

    private fun layOut() {
        shadowOf(Looper.getMainLooper()).idle()
        view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1080, 2000)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        list().measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(list().height.coerceAtLeast(1), View.MeasureSpec.EXACTLY))
        list().layout(list().left, list().top, list().right, list().bottom)
    }

    private fun list(): RecyclerView = view.getChildAt(0) as RecyclerView

    private fun line(position: Int): TextView? = list().findViewHolderForAdapterPosition(position)?.itemView as TextView?

    private fun synced() = Lyrics(
        parseLrc("[00:01.00]Erste Zeile\n[00:05.00]Zweite Zeile\n[00:09.00]\n[00:12.00]Vierte Zeile",
            trimEnabled = true, multiLineEnabled = false)!!,
        LyricsSource.SIDECAR_LRC
    )

    private fun findText(group: ViewGroup, text: String): TextView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is TextView && child.text == text) return child
            if (child is ViewGroup) findText(child, text)?.let { return it }
        }
        return null
    }

    @Test
    fun syncedLinesEmphasiseThePlayingOne() {
        view.show(synced(), Color.WHITE, Color.LTGRAY, Color.BLACK)
        layOut()
        assertEquals(4, list().adapter!!.itemCount)
        // An empty line is an instrumental part.
        assertEquals("♪", line(2)!!.text.toString())
        view.setPosition(5_500)
        layOut()
        val playing = line(1)!!
        assertEquals(Typeface.BOLD, playing.typeface.style)
        assertEquals(1f, playing.scaleX)
        assertEquals(Color.WHITE, playing.currentTextColor)
        val neighbour = line(0)!!
        assertTrue(neighbour.scaleX < 1f)
        assertFalse(neighbour.typeface.isBold)
        assertEquals(Color.LTGRAY and 0xFFFFFF, neighbour.currentTextColor and 0xFFFFFF)
        // The next line takes over.
        view.setPosition(12_500)
        layOut()
        assertEquals(Typeface.BOLD, line(3)!!.typeface.style)
        assertFalse(line(1)!!.typeface.isBold)
    }

    @Test
    fun aLongPressOrTalkBackJumpsToTheLine() {
        view.show(synced(), Color.WHITE, Color.LTGRAY, Color.BLACK)
        layOut()
        assertTrue(line(1)!!.performLongClick())
        assertEquals(listOf("seek 5000"), events)
        val info = AccessibilityNodeInfoCompat.obtain()
        androidx.core.view.ViewCompat.onInitializeAccessibilityNodeInfo(line(3)!!, info)
        assertTrue(info.actionList.any {
            it.id == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK && it.label == view.context.getString(R.string.music_lyrics_jump)
        })
    }

    @Test
    fun plainTextReadsEvenlyAndCannotJump() {
        view.show(
            Lyrics(parseLrc("Erste Zeile\nZweite Zeile", trimEnabled = true, multiLineEnabled = false)!!,
                LyricsSource.EMBEDDED_UNSYNCED),
            Color.WHITE, Color.LTGRAY, Color.BLACK
        )
        layOut()
        view.setPosition(5_000)
        for (position in 0..1) {
            val line = line(position)!!
            assertEquals(1f, line.scaleX)
            assertEquals(Color.WHITE, line.currentTextColor)
            assertFalse(line.isLongClickable)
        }
        assertFalse(line(0)!!.performLongClick())
        assertTrue(events.isEmpty())
    }

    @Test
    fun theHeaderNamesTheSongAndItsButtonsWork() {
        view.setSong("Nachtfahrt", "Zoë")
        view.setPlayback(showPlay = true, accent = Color.BLUE, onAccent = Color.WHITE)
        val playPause = view.findViewById<ImageButton>(R.id.lyricsPlayPause)
        assertEquals(view.context.getString(R.string.audio_player_play), playPause.contentDescription)
        view.setPlayback(showPlay = false, accent = Color.BLUE, onAccent = Color.WHITE)
        assertEquals(view.context.getString(R.string.audio_player_pause), playPause.contentDescription)
        playPause.performClick()
        assertTrue(findText(view, "Nachtfahrt") != null)
        assertTrue(findText(view, "Zoë") != null)
        var close: View? = null
        fun walk(group: ViewGroup) {
            for (i in 0 until group.childCount) {
                val child = group.getChildAt(i)
                if (child.contentDescription == view.context.getString(R.string.music_lyrics_close)) close = child
                if (child is ViewGroup) walk(child)
            }
        }
        walk(view)
        close!!.performClick()
        assertEquals(listOf("play", "close"), events)
    }
}
