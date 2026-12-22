/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.audio

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.dispose
import coil.load
import com.google.android.material.color.MaterialColors
import com.google.common.util.concurrent.ListenableFuture
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.coil.SongCover
import me.zhanghai.android.files.databinding.MusicMiniPlayerBinding
import me.zhanghai.android.files.player.AudioPlaybackService
import me.zhanghai.android.files.player.AudioPlayerCommands
import me.zhanghai.android.files.player.PlaybackStateStore
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.ui.Motion
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.util.valueCompat

/**
 * The bar that shows what plays now: cover, title, artist, play/pause and a thin progress line; a tap opens the player.
 * It follows the playback service's session through a [MediaController]: [start] in onStart, [stop] in onStop.
 *
 * The music library has it with a Next button and shows the saved queue while the session is empty. With [closable]
 * (home, file list) it has a close button instead of Next and shows only a live session: it connects while the
 * service reports an item in its session and lets go when it reports none, so asking never starts the service (and
 * never puts up a notification) and a song started elsewhere shows the bar at once.
 *
 * @param lookup the library's song for a media id, for tags and cover the session does not carry
 * @param savedState the queue the service saved, shown (paused) while nothing is in the session
 * @param onChanged called after every refresh with what is shown, or null while the bar is hidden
 */
@androidx.annotation.OptIn(UnstableApi::class)
class MiniPlayer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val views: MusicMiniPlayerBinding,
    private val closable: Boolean = false,
    private val lookup: (String?) -> MusicSong? = { null },
    private val savedState: () -> PlaybackStateStore.State? = { null },
    private val onChanged: (Now?) -> Unit = {}
) {
    class Now(val title: CharSequence, val artist: CharSequence, val art: Any?, val album: String?)

    var controller: MediaController? = null
        private set

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val handler = Handler(Looper.getMainLooper())
    private var accent: Int? = null
    private var coverColors = true
    private var colorAnimator: ValueAnimator? = null
    private var artKey: Any? = null
    private var hiding = false
    private var closing = false

    private val resumeNotice = ResumeNotice(
        context, { views.root }, { views.root.takeIf { it.isShown } },
        { (context as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != false }
    )

    private val progressUpdater = object : Runnable {
        override fun run() {
            updateProgress()
            if (controller?.isPlaying == true) handler.postDelayed(this, PROGRESS_UPDATE_INTERVAL_MS)
        }
    }
    private val sessionObserver = Observer<Boolean> { hasItem ->
        if (hasItem) {
            if (controllerFuture == null) connect()
        } else {
            release()
            hide()
            onChanged(null)
        }
    }
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            // The service's extras arrive before the item they are about: the notice waits for it.
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
                controller?.let { resumeNotice.show(it, it.sessionExtras) }
            }
            update()
        }
    }

    init {
        views.next.isVisible = !closable
        views.close.isVisible = closable
        views.root.setOnClickListener { context.startActivitySafe(AudioPlayerActivity.createResumeIntent(context)) }
        views.playPause.setOnClickListener {
            // With nothing in the session, play() makes the service resume the saved queue.
            controller?.let { Util.handlePlayPauseButtonAction(it) }
        }
        views.next.setOnClickListener { controller?.seekToNextMediaItem() }
        views.close.setOnClickListener { close() }
    }

    fun start() {
        // Back from Ordo Musik's settings with "Colours from the cover" switched: the bar follows.
        if (coverColors != Settings.MUSIC_COVER_COLORS.valueCompat) artKey = null
        closing = false
        if (closable) {
            // Reports the current state at once, then every change.
            AudioPlaybackService.hasItem.observeForever(sessionObserver)
            return
        }
        connect()
    }

    private fun connect() {
        val future = MediaController.Builder(
            context, SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
        ).setListener(object : MediaController.Listener {
            override fun onExtrasChanged(controller: MediaController, extras: Bundle) =
                resumeNotice.show(controller, extras)
        }).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture !== future) return@addListener
            val newController = try {
                future.get()
            } catch (e: Exception) {
                e.printStackTrace()
                controllerFuture = null
                return@addListener
            }
            controller = newController
            newController.addListener(playerListener)
            update()
            resumeNotice.show(newController, newController.sessionExtras)
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        handler.removeCallbacks(progressUpdater)
        colorAnimator?.cancel()
        if (closable) AudioPlaybackService.hasItem.removeObserver(sessionObserver)
        release()
    }

    private fun release() {
        closing = false
        resumeNotice.dismiss()
        controller?.removeListener(playerListener)
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    /**
     * Ends playback: the service fades out, empties the session and stops, so its notification goes with it. The bar
     * hides now and lets go of its controller when the service has answered.
     */
    private fun close() {
        // Still connecting after a return to the screen: hiding now would leave the music playing with no bar.
        val current = controller ?: return
        closing = true
        hide()
        onChanged(null)
        val done = current.sendCustomCommand(AudioPlayerCommands.CLOSE, Bundle.EMPTY)
        done.addListener({ if (controller === current) release() }, ContextCompat.getMainExecutor(context))
    }

    fun update() {
        if (closing) return
        val player = controller
        val item = player?.currentMediaItem
        val saved = savedState()
        val title: CharSequence
        val artist: CharSequence?
        val art: Any?
        val album: String?
        val showPlay: Boolean
        val isPlaying = player?.isPlaying == true
        if (item != null) {
            val metadata = player.mediaMetadata
            val song = lookup(item.mediaId)
            title = metadata.title?.takeIf { it.isNotBlank() } ?: song?.title ?: metadata.displayTitle
                ?: context.getString(R.string.audio_player_unknown_title)
            artist = metadata.artist?.takeIf { it.isNotBlank() } ?: song?.artist
            art = metadata.artworkData ?: song?.let { SongCover(it.path, it.artUri, it.dateModifiedMs, it.sizeBytes) }
                ?: if (closable) filePath(item.mediaId)?.let { SongCover(it, null) } else null
            album = song?.album ?: metadata.albumTitle?.toString()
            showPlay = Util.shouldShowPlayButton(player)
        } else if (!closable && saved != null && player != null) {
            val pathUri = saved.paths[saved.currentIndex]
            val song = lookup(pathUri)
            title = song?.title ?: pathUri.substringAfterLast('/')
            artist = song?.artist
            art = song?.let { SongCover(it.path, it.artUri, it.dateModifiedMs, it.sizeBytes) }
            album = song?.album
            showPlay = true
        } else {
            hide()
            onChanged(null)
            return
        }
        val artistText = artist ?: context.getString(R.string.audio_player_unknown_artist)
        views.miniTitle.text = title
        views.miniArtist.text = artistText
        onChanged(Now(title, artistText, art, album))
        views.root.contentDescription = context.getString(R.string.music_now_playing, title, artistText)
        views.playPause.setImageResource(if (showPlay) R.drawable.play_icon_24dp else R.drawable.pause_icon_24dp)
        views.playPause.contentDescription =
            context.getString(if (showPlay) R.string.audio_player_play else R.string.audio_player_pause)
        val hasNext = item != null && player.hasNextMediaItem()
        views.next.isEnabled = hasNext
        views.next.alpha = if (hasNext) 1f else DISABLED_ALPHA
        val key = (art as? ByteArray)?.contentHashCode() ?: art
        if (key != artKey || !views.root.isVisible) {
            artKey = key
            views.art.collage.isVisible = false
            views.art.cover.loadCover(art, MusicPlaceholderDrawable(context, album, R.drawable.audio_icon_white_24dp)) {
                tint(it, key)
            }
            if (art == null) tint(null, key)
        }
        // A quiet, still wave while music plays, flat when paused. It does not flow: MDC moves it every display frame,
        // which cost about 9 % of a core on the Galaxy Tab S9 Ultra (18.11.2026) for a 2 dp line.
        views.progress.waveAmplitude =
            if (isPlaying) context.resources.getDimensionPixelSize(R.dimen.music_mini_wave_amplitude) else 0
        show()
        handler.removeCallbacks(progressUpdater)
        progressUpdater.run()
    }

    private fun show() {
        val root = views.root
        if (hiding) {
            hiding = false
            root.animate().cancel()
            root.alpha = 1f
        }
        if (!root.isVisible) {
            root.isVisible = true
            if (Motion.any) {
                root.alpha = 0f
                root.animate().alpha(1f).setDuration(FADE_MS).start()
            }
        }
    }

    private fun hide() {
        handler.removeCallbacks(progressUpdater)
        val root = views.root
        if (!root.isVisible || hiding) return
        if (closable && Motion.any) {
            hiding = true
            root.animate().alpha(0f).setDuration(FADE_MS).withEndAction {
                if (hiding) {
                    hiding = false
                    root.isVisible = false
                    root.alpha = 1f
                    onChanged(null)
                }
            }.start()
        } else {
            root.isVisible = false
        }
    }

    private fun updateProgress() {
        val player = controller ?: return
        val (position, duration) = if (player.currentMediaItem != null) {
            player.currentPosition to player.duration
        } else {
            val saved = savedState() ?: return
            saved.positionMs to (lookup(saved.paths[saved.currentIndex])?.durationMs ?: 0L)
        }
        val progress = if (duration > 0 && duration != C.TIME_UNSET) {
            (position.coerceIn(0L, duration) * PROGRESS_MAX / duration).toInt()
        } else 0
        views.progress.setProgressCompat(progress, false)
    }

    /**
     * The bar takes on the playing cover's colour like the player: the card tinted towards it, the wave in its
     * accent, both WCAG-checked by [AudioPlayerColorWash.scheme] and computed off the main thread; no cover or a failed
     * check keeps the theme's colours.
     */
    private fun tint(drawable: Drawable?, key: Any?) {
        val surface = MaterialColors.getColor(views.root, com.google.android.material.R.attr.colorSurfaceVariant)
        val onSurface = MaterialColors.getColor(views.root, com.google.android.material.R.attr.colorOnSurface)
        val primary = MaterialColors.getColor(views.root, androidx.appcompat.R.attr.colorPrimary)
        coverColors = Settings.MUSIC_COVER_COLORS.valueCompat
        // "Colours from the cover" off (Ordo Musik › Settings): the chosen accent.
        // Coil may recycle its bitmap when the view goes; the pixels are copied here, before leaving the main thread.
        val sample = (drawable as? BitmapDrawable)?.bitmap?.takeIf { coverColors }?.let(::samplePixels)
        if (sample == null) {
            applyColors(surface, primary)
            return
        }
        val isLight = ColorUtils.calculateLuminance(surface) > 0.5
        scope.launch {
            val scheme = withContext(Dispatchers.Default) {
                AudioPlayerColorWash.seed(sample)?.let { AudioPlayerColorWash.scheme(it, surface, onSurface, isLight) }
            }
            if (key != artKey) return@launch
            applyColors(scheme?.tint ?: surface, scheme?.accent ?: primary)
        }
    }

    private fun samplePixels(bitmap: Bitmap): IntArray? = try {
        if (bitmap.isRecycled) null else {
            val small = Bitmap.createScaledBitmap(bitmap, TINT_SAMPLE, TINT_SAMPLE, true)
            val pixels = IntArray(TINT_SAMPLE * TINT_SAMPLE)
            small.getPixels(pixels, 0, TINT_SAMPLE, 0, 0, TINT_SAMPLE, TINT_SAMPLE)
            if (small !== bitmap) small.recycle()
            pixels
        }
    } catch (e: RuntimeException) {
        null
    }

    private fun applyColors(card: Int, accent: Int) {
        val from = views.root.cardBackgroundColor.defaultColor
        val fromAccent = this.accent ?: accent
        this.accent = accent
        colorAnimator?.cancel()
        val evaluator = ArgbEvaluator()
        fun apply(f: Float) {
            views.root.setCardBackgroundColor(evaluator.evaluate(f, from, card) as Int)
            val a = evaluator.evaluate(f, fromAccent, accent) as Int
            views.progress.setIndicatorColor(a)
            views.progress.trackColor = ColorUtils.setAlphaComponent(a, TRACK_ALPHA)
        }
        if (!Motion.any || !views.root.isShown) {
            apply(1f)
            return
        }
        colorAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = TINT_FADE_MS
            addUpdateListener { apply(it.animatedFraction) }
            start()
        }
    }

    private companion object {
        const val PROGRESS_MAX = 1_000
        // Once a second, like the player: a screen that redraws more often never goes idle for accessibility tools.
        const val PROGRESS_UPDATE_INTERVAL_MS = 1_000L
        const val FADE_MS = 200L
        const val TINT_SAMPLE = 24
        const val TINT_FADE_MS = 300L
        const val TRACK_ALPHA = 0x3d
        const val DISABLED_ALPHA = 0.38f
    }
}

/** The local path of a `file:` media id, or null for anything else (a server, another app's content). */
internal fun filePath(mediaId: String?): String? =
    mediaId?.takeIf { it.startsWith("file:") }?.let { runCatching { URI.create(it).path }.getOrNull() }

internal fun ImageView.loadCover(data: Any?, placeholder: Drawable?, onLoaded: ((Drawable?) -> Unit)? = null) {
    if (data == null) {
        dispose()
        setImageDrawable(placeholder)
        return
    }
    load(data) {
        placeholder(placeholder)
        error(placeholder)
        crossfade(Motion.any)
        // Coil's own key for a file reads its date on the main thread (#409); a cover is keyed by its path instead.
        // shortcut: a cover file replaced while Ordo runs shows the old picture until restart; key with the song's
        // modification time (read off the main thread) if that ever matters.
        coverMemoryKey(data)?.let { memoryCacheKey(it) }
        if (onLoaded != null) {
            // The tint reads the cover's pixels, which a hardware bitmap does not allow.
            allowHardware(false)
            listener(onSuccess = { _, result -> onLoaded(result.drawable) }, onError = { _, _ -> onLoaded(null) })
        }
    }
}

/** A memory-cache key for a cover that is a local file, so Coil does not stat the file on the main thread. */
internal fun coverMemoryKey(data: Any?): String? = when (data) {
    is java.io.File -> data.path
    is Uri -> data.takeIf { it.scheme == "file" }?.path
    is String -> data.takeIf { it.startsWith("/") } ?: data.takeIf { it.startsWith("file:") }?.let { filePath(it) }
    else -> null
}?.let { "cover:$it" }

/** The room a list leaves under its last row for the bar: its height and margins, while it shows. */
internal fun miniPlayerSpace(visible: Boolean, height: Int, marginTop: Int, marginBottom: Int): Int =
    if (visible) height + marginTop + marginBottom else 0

/** How far the bar stands above the screen's bottom edge: above the selection bar while that shows, else above the system bar. */
internal fun miniPlayerLift(insetBottom: Int, selectionBarHeight: Int, selectionBarVisible: Boolean): Int =
    if (selectionBarVisible) maxOf(insetBottom, selectionBarHeight) else insetBottom

/** The room a list leaves under its last row for the bar beyond what its bottom padding already holds. */
internal fun miniPlayerListExtra(space: Int, lift: Int, listPaddingBottom: Int): Int =
    if (space > 0) maxOf(0, space + lift - listPaddingBottom) else 0

/** The bar's side insets as (start, end): the system's left and right swap in a right-to-left layout. */
internal fun miniPlayerSideInsets(left: Int, right: Int, rtl: Boolean): Pair<Int, Int> =
    if (rtl) right to left else left to right
