/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.viewer.video.background

import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.session.MediaController
import java.text.Collator
import java8.nio.file.Paths
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.VideoPlayerActivityBinding
import me.zhanghai.android.files.file.MimeType
import me.zhanghai.android.files.file.guessFromPath
import me.zhanghai.android.files.file.isVideo
import me.zhanghai.android.files.provider.common.newDirectoryStream
import me.zhanghai.android.files.viewer.video.VideoPlayerActivity
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat
import me.zhanghai.android.files.viewer.video.VideoPrefs
import me.zhanghai.android.files.viewer.video.VideoRepeatMode
import me.zhanghai.android.files.viewer.audio.KlangMath
import me.zhanghai.android.files.viewer.audio.KlangPictureView
import me.zhanghai.android.files.viewer.audio.KlangSheet

/** The open video player's session, for [VideoPlaybackService] and the notification's way back to it. */
object VideoBackground {
    /** Picture-in-picture for this app on this device: feature, Android 8+ and the user's app-op in system settings. */
    fun pipAvailability(context: Context): VideoBackgroundRules.PipAvailability {
        val hasFeature = context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || runCatching {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val uid = android.os.Process.myUid()
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, uid, context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, uid, context.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(true)
        return VideoBackgroundRules.pipAvailability(Build.VERSION.SDK_INT, hasFeature, allowed)
    }

    @Volatile
    var session: MediaSession? = null
        internal set
    @Volatile
    var taskId: Int = -1
        internal set

    /** The video screen in front or still playing as sound only, a Tresor video too: where media keys go (#303). */
    @Volatile
    var mediaKeySession: MediaSession? = null
        internal set

    /**
     * [VideoActions] for Ordo's own code (later automation): [controller] is a MediaController connected to
     * [session]'s token, e.g. `MediaController.Builder(context, session.token).buildAsync()`. Playing a file or folder
     * opens the player screen (from the foreground only, Android's rule for starting activities).
     */
    fun actions(context: Context, controller: MediaController): VideoActions {
        val collator = Collator.getInstance()
        return ControllerVideoActions(
            controller, controller::sendCustomCommand,
            listVideos = { folder ->
                runCatching {
                    Paths.get(folder).newDirectoryStream().use { stream ->
                        stream.filter { MimeType.guessFromPath(it.toString()).isVideo }.map { it.toString() }
                    }
                }.getOrDefault(emptyList())
            },
            open = { paths, startIndex ->
                val intent = Intent(context, VideoPlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                VideoPlayerActivity.putExtras(intent, paths.map { Paths.get(it) }, startIndex)
                context.startActivity(intent)
            },
            comparator = { a, b -> collator.compare(a, b) }
        )
    }
}

/**
 * Everything of phase 3 for one player screen: "Sound only" in the background ([VideoPlaybackService]),
 * picture-in-picture with ±jump and play/pause, the sleep timer, and the session's commands for trusted controllers
 * ([VideoCommands]). The player stays the activity's; this class builds its session.
 */
@UnstableApi
class VideoBackgroundController(
    private val activity: AppCompatActivity,
    private val binding: VideoPlayerActivityBinding,
    /** The entries of ⋮ › More (VideoMoreSheet). */
    private val moreMenu: android.view.Menu,
    private val player: ExoPlayer,
    sessionId: String,
    private val repeat: () -> VideoRepeatMode,
    private val setRepeat: (VideoRepeatMode) -> Unit,
    // Tresor videos: no "Sound only" service and notification, no picture-in-picture (library-pro, #101).
    private val vault: Boolean = false,
    // A subtitle language set by command replaces the subtitle file on screen (#99): one source at a time.
    private val onSubtitleTracksChosen: () -> Unit = {},
    // The sleep timer's fade goes through the sound engine's VolumeMix, not straight to the player.
    sleepVolume: (Float) -> Unit = { player.volume = it }
) {
    private val handler = Handler(Looper.getMainLooper())
    val sleepTimer = VideoSleepTimer(player, handler, sleepVolume)
    private val frameLoader = VideoFrameLoader(activity.applicationContext) { player }
    private val pipSupported = !vault && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    // Picture-in-picture was used since the screen was last in front: closing that window pauses.
    private var pipUsed = false
    private var soundOnly = false

    // Enabled only while Back would really enter picture-in-picture (see updateBackCallback), so without the switch
    // it is never in the way and the system's predictive back stays. Registered before the screen's other Back
    // callbacks (frame-step mode), so those come first.
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (backEntersPip() && enterPip()) return
            isEnabled = false
            activity.onBackPressedDispatcher.onBackPressed()
            updateBackCallback()
        }
    }

    private fun backEntersPip(): Boolean = VideoBackgroundRules.backEntersPip(
        VideoBackgroundPrefs.BACK_PIP.valueCompat,
        if (vault) VideoBackgroundRules.PipAvailability.UNSUPPORTED else VideoBackground.pipAvailability(activity),
        player.isPlaying,
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            (activity.isInMultiWindowMode || activity.isInPictureInPictureMode)
    )

    private fun updateBackCallback() {
        backCallback.isEnabled = backEntersPip()
    }

    val session: MediaSession = MediaSession.Builder(activity, player)
        .setId(sessionId)
        .setCallback(SessionCallback())
        .setBitmapLoader(frameLoader)
        .setSessionActivity(
            PendingIntent.getActivity(
                activity, 0, Intent(activity, VideoSessionActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
        .build()

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_VIDEO_SIZE_CHANGED
                )) updatePip()
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) updateBackCallback()
        }
    }

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val jumpMs = VideoPrefs.jumpSeconds(Settings.VIDEO_JUMP.valueCompat) * 1_000L
            when (intent.getIntExtra(EXTRA_CONTROL, -1)) {
                CONTROL_BACK -> player.seekTo((player.currentPosition - jumpMs).coerceAtLeast(0L))
                CONTROL_AHEAD -> {
                    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
                    val target = player.currentPosition + jumpMs
                    player.seekTo(duration?.let { target.coerceAtMost(it) } ?: target)
                }
                CONTROL_PLAY_PAUSE -> if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                    player.play()
                } else {
                    // Not VideoPicture.prepare (#104): the PiP button resumes at once, the pipeline choice stays.
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    Util.handlePlayPauseButtonAction(player)
                }
            }
        }
    }

    init {
        // A Tresor session is never the one VideoPlaybackService or other controllers pick up (#101).
        if (!vault) {
            VideoBackground.session = session
            VideoBackground.taskId = activity.taskId
        }
        player.addListener(playerListener)
        activity.onBackPressedDispatcher.addCallback(activity, backCallback)
        VideoBackgroundPrefs.BACK_PIP.observe(activity) { updateBackCallback() }
        updateBackCallback()
        if (pipSupported) {
            ContextCompat.registerReceiver(
                activity, pipReceiver, IntentFilter(ACTION_PIP), ContextCompat.RECEIVER_NOT_EXPORTED
            )
            moreMenu.findItem(R.id.actionPip)?.isVisible = true
            // The window grows out of where the picture is (sourceRectHint).
            binding.playerView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePip() }
        }
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // The screen in front is the active player; the service takes its session (onStartCommand).
                VideoBackground.mediaKeySession = session
                if (!vault) {
                    VideoBackground.session = session
                    VideoBackground.taskId = activity.taskId
                }
                if (soundOnly) {
                    soundOnly = false
                    setVideoDisabled(false)
                }
                if (!vault && VideoBackgroundPrefs.BACKGROUND.valueCompat == VideoBackgroundPrefs.BACKGROUND_AUDIO) {
                    // Started while the screen is in front, so the service may go to the foreground when the video
                    // plays; Android 12+ forbids that from the background.
                    runCatching { activity.startService(Intent(activity, VideoPlaybackService::class.java)) }
                } else {
                    activity.stopService(Intent(activity, VideoPlaybackService::class.java))
                }
            }

            override fun onResume(owner: LifecycleOwner) {
                pipUsed = false
                updateBackCallback()
            }
        })
        updatePip()
    }

    /** From the activity's onStop: true when the video keeps playing as sound only, false when it should pause. */
    fun onStop(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            VideoBackgroundRules.dismissedPip(pipUsed, activity.isInPictureInPictureMode)) {
            player.stop()
            activity.finish()
        }
        val keep = VideoBackgroundRules.keepsPlaying(
            VideoBackgroundPrefs.BACKGROUND.valueCompat, player.isPlaying, pipUsed, activity.isInPictureInPictureMode,
            activity.isFinishing, vault
        )
        if (keep) {
            soundOnly = true
            setVideoDisabled(true)
        } else if (VideoBackground.mediaKeySession === session) {
            VideoBackground.mediaKeySession = null
        }
        return keep
    }

    fun onUserLeaveHint() {
        // Android 12+ enters by itself (setAutoEnterEnabled), more smoothly.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            VideoBackgroundRules.entersPip(VideoBackgroundPrefs.PIP.valueCompat, pipSupported, player.isPlaying)) {
            enterPip()
        }
    }

    fun onMultiWindowModeChanged() = updateBackCallback()

    fun enterPip(): Boolean {
        if (!pipSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        // The user may have switched picture-in-picture off for Ordo in the system settings.
        return runCatching { activity.enterPictureInPictureMode(pipParams()) }.getOrDefault(false)
    }

    fun onPictureInPictureModeChanged(inPip: Boolean) {
        if (inPip) pipUsed = true
        updateBackCallback()
        // The controls, hints and pills stay as they are but draw nothing in the small window; only the picture
        // (with its subtitles) is left. Their own show/hide logic keeps running and is right again afterwards.
        val root = binding.root
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            if (child !== binding.playerView) child.clipBounds = if (inPip) Rect() else null
        }
        // The window was closed, not expanded: end its activity (onStop may come before or after this).
        if (!inPip && !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            player.stop()
            activity.finish()
        }
    }

    fun release() {
        player.removeListener(playerListener)
        sleepTimer.release()
        if (pipSupported) runCatching { activity.unregisterReceiver(pipReceiver) }
        // A second player may have taken over meanwhile: only the active one ends the service.
        if (VideoBackground.mediaKeySession === session) VideoBackground.mediaKeySession = null
        if (VideoBackground.session === session) {
            VideoBackground.session = null
            activity.stopService(Intent(activity, VideoPlaybackService::class.java))
        }
        frameLoader.release()
    }

    private fun setVideoDisabled(disabled: Boolean) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled).build()
    }

    private fun updatePip() {
        if (!pipSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching { activity.setPictureInPictureParams(pipParams()) }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun pipParams(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
        val size = player.videoSize
        VideoBackgroundRules.pipAspect(size.width, size.height, size.pixelWidthHeightRatio)?.let { (width, height) ->
            builder.setAspectRatio(Rational(width, height))
        }
        val content = binding.playerView.findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
            ?: binding.playerView
        val rect = Rect()
        if (content.getGlobalVisibleRect(rect) && !rect.isEmpty) builder.setSourceRectHint(rect)
        val jump = VideoPrefs.jumpSeconds(Settings.VIDEO_JUMP.valueCompat)
        val playing = !Util.shouldShowPlayButton(player)
        val (backIcon, aheadIcon) = when (jump) {
            5 -> R.drawable.video_replay_5_icon_24dp to R.drawable.video_forward_5_icon_24dp
            30 -> R.drawable.video_replay_30_icon_24dp to R.drawable.video_forward_30_icon_24dp
            // Material Symbols has no replay_15; the 10 s symbols are the closest.
            else -> R.drawable.video_replay_10_icon_24dp to R.drawable.video_forward_10_icon_24dp
        }
        val actions = listOf(
            action(CONTROL_BACK, backIcon, activity.getString(R.string.video_player_seek_back_n, jump)),
            if (playing) {
                action(CONTROL_PLAY_PAUSE, R.drawable.pause_icon_24dp, activity.getString(R.string.video_player_pause))
            } else {
                action(CONTROL_PLAY_PAUSE, R.drawable.play_icon_24dp, activity.getString(R.string.video_player_play))
            },
            action(CONTROL_AHEAD, aheadIcon, activity.getString(R.string.video_player_seek_ahead_n, jump))
        )
        builder.setActions(actions.take(activity.maxNumPictureInPictureActions.coerceAtLeast(1)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(
                VideoBackgroundRules.entersPip(VideoBackgroundPrefs.PIP.valueCompat, true, player.isPlaying)
            )
            // A video keeps its shape; a seamless resize would stretch it mid-way.
            builder.setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun action(control: Int, @DrawableRes icon: Int, title: String): RemoteAction =
        RemoteAction(
            Icon.createWithResource(activity, icon), title, title,
            PendingIntent.getBroadcast(
                activity, control,
                Intent(ACTION_PIP).setPackage(activity.packageName).putExtra(EXTRA_CONTROL, control),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )

    /**
     * Segments, never a slider: off, 15/30/45/60 min, end of the video, under Ordo Musik's sleep picture (the arc is
     * the time left). The checked one is what runs now.
     */
    fun showSleepTimerSheet() {
        val sheet = KlangSheet(activity, R.drawable.audio_timer_icon_24dp, R.string.video_player_sleep_timer)
        val remaining = when {
            !sleepTimer.isActive -> null
            sleepTimer.endOfVideo -> activity.getString(R.string.video_sleep_remaining_end)
            else -> activity.getString(R.string.video_sleep_remaining_format, KlangMath.remainingMinutes(sleepTimer.remainingMs))
        }
        sheet.info(remaining)
        val card = sheet.card(R.drawable.audio_moon_icon_24dp, null)
        card.addView(KlangPictureView(activity).apply {
            kind = KlangPictureView.Kind.SLEEP
            setState(
                sleepTimer.isActive,
                KlangMath.sleepFraction(sleepTimer.endOfVideo, sleepTimer.minutes, sleepTimer.remainingMs)
            )
            contentDescription = remaining ?: activity.getString(R.string.video_sleep_off)
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            activity.resources.getDimensionPixelSize(R.dimen.klang_picture_height_tall)
        ))
        val labels = listOf(activity.getString(R.string.video_sleep_off)) +
            SLEEP_MINUTES.map { activity.getString(R.string.video_sleep_minutes_format, it) } +
            activity.getString(R.string.video_sleep_end_of_video)
        val checked = when {
            !sleepTimer.isActive -> 0
            sleepTimer.endOfVideo -> labels.lastIndex
            else -> SLEEP_MINUTES.indexOf(sleepTimer.minutes) + 1
        }
        sheet.segments(card, labels, checked, 3, tall = true) { index ->
            when (index) {
                0 -> setSleepTimer(0, false)
                labels.lastIndex -> setSleepTimer(0, true)
                else -> setSleepTimer(SLEEP_MINUTES[index - 1], false)
            }
            sheet.dialog.dismiss()
        }
        sheet.show()
    }

    private fun setSleepTimer(minutes: Int, endOfVideo: Boolean) {
        sleepTimer.set(minutes, endOfVideo)
        val message = when {
            sleepTimer.endOfVideo -> activity.getString(R.string.video_sleep_set_end)
            sleepTimer.isActive -> activity.getString(R.string.video_sleep_set_format, sleepTimer.minutes)
            else -> activity.getString(R.string.video_sleep_cancelled)
        }
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    private fun tracks(type: Int): List<VideoTrackInfo> =
        player.currentTracks.groups.withIndex().filter { it.value.type == type }.flatMap { (groupIndex, group) ->
            (0 until group.length).map { index ->
                VideoTrackInfo(
                    groupIndex, index, group.getTrackFormat(index).language, group.isTrackSupported(index),
                    group.isTrackSelected(index)
                )
            }
        }

    private fun selectedLanguage(type: Int): String? =
        tracks(type).firstOrNull { it.selected }?.let { VideoSelection.normalizeLanguage(it.language) }

    /** [language] blank: audio goes back to the player's own choice, subtitles go off. False if no track matches. */
    private fun setLanguage(type: Int, language: String?): Boolean {
        val builder = player.trackSelectionParameters.buildUpon().clearOverridesOfType(type)
        if (language.isNullOrBlank()) {
            if (type == C.TRACK_TYPE_TEXT) {
                onSubtitleTracksChosen()
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            }
            player.trackSelectionParameters = builder.build()
            return true
        }
        val track = VideoSelection.matchTrack(tracks(type), language) ?: return false
        if (type == C.TRACK_TYPE_TEXT) onSubtitleTracksChosen()
        val group = player.currentTracks.groups[track.groupIndex]
        builder.setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
        // Later videos of the queue prefer the same language.
        if (type == C.TRACK_TYPE_AUDIO) builder.setPreferredAudioLanguage(language)
        else builder.setPreferredTextLanguage(language)
        player.trackSelectionParameters = builder.build()
        return true
    }

    private fun state(): VideoState = VideoState(
        mediaId = player.currentMediaItem?.mediaId,
        positionMs = player.currentPosition,
        durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
        playing = player.isPlaying,
        speed = player.playbackParameters.speed,
        repeat = repeat(),
        sleepRemainingMs = sleepTimer.remainingMs,
        sleepEndOfVideo = sleepTimer.endOfVideo,
        audioLanguage = selectedLanguage(C.TRACK_TYPE_AUDIO),
        subtitleLanguage = selectedLanguage(C.TRACK_TYPE_TEXT)
    )

    /**
     * Controllers (media keys, the notification, the system) may play and seek but never hand the player items of
     * their own: that would bypass the player's launch rule. Ordo's own controllers and trusted (system) ones also
     * get [VideoCommands].
     */
    private inner class SessionCallback : MediaSession.Callback {
        private fun mayCommand(session: MediaSession, controller: MediaSession.ControllerInfo): Boolean =
            controller.isTrusted ||
                (controller.packageName == activity.packageName && !session.isMediaNotificationController(controller))

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val builder = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            if (mayCommand(session, controller)) {
                builder.setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .apply { VideoCommands.ALL.forEach(::add) }.build()
                )
            }
            return builder.build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (!mayCommand(session, controller)) return result(SessionResult.RESULT_ERROR_PERMISSION_DENIED)
            return when (customCommand.customAction) {
                VideoCommands.ACTION_SLEEP_TIMER -> {
                    sleepTimer.set(
                        args.getInt(VideoCommands.EXTRA_MINUTES), args.getBoolean(VideoCommands.EXTRA_END_OF_VIDEO)
                    )
                    result(SessionResult.RESULT_SUCCESS)
                }
                VideoCommands.ACTION_SET_AUDIO_LANGUAGE ->
                    languageResult(setLanguage(C.TRACK_TYPE_AUDIO, args.getString(VideoCommands.EXTRA_LANGUAGE)))
                VideoCommands.ACTION_SET_SUBTITLE_LANGUAGE ->
                    languageResult(setLanguage(C.TRACK_TYPE_TEXT, args.getString(VideoCommands.EXTRA_LANGUAGE)))
                VideoCommands.ACTION_SET_REPEAT -> {
                    setRepeat(VideoRepeatMode.decode(args.getString(VideoCommands.EXTRA_REPEAT)))
                    result(SessionResult.RESULT_SUCCESS)
                }
                VideoCommands.ACTION_CYCLE_REPEAT -> {
                    val mode = VideoSelection.nextRepeat(repeat())
                    setRepeat(mode)
                    Futures.immediateFuture(
                        SessionResult(SessionResult.RESULT_SUCCESS, bundleOf(VideoCommands.EXTRA_REPEAT to mode.name))
                    )
                }
                VideoCommands.ACTION_GET_STATE ->
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, state().toBundle()))
                else -> result(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<androidx.media3.common.MediaItem>
        ): ListenableFuture<MutableList<androidx.media3.common.MediaItem>> =
            Futures.immediateFailedFuture(UnsupportedOperationException())

        private fun languageResult(found: Boolean) =
            result(if (found) SessionResult.RESULT_SUCCESS else SessionResult.RESULT_ERROR_BAD_VALUE)

        private fun result(code: Int): ListenableFuture<SessionResult> = Futures.immediateFuture(SessionResult(code))
    }

    companion object {
        private const val ACTION_PIP = "me.zhanghai.android.files.video.PIP_CONTROL"
        private const val EXTRA_CONTROL = "control"
        private const val CONTROL_BACK = 1
        private const val CONTROL_PLAY_PAUSE = 2
        private const val CONTROL_AHEAD = 3
        private val SLEEP_MINUTES = intArrayOf(15, 30, 45, 60)
    }
}

/**
 * Where the media notification and the lock screen lead: back to the player that is playing, in whatever task it
 * lives (a new player instance would have nothing to play). Shows nothing itself.
 */
class VideoSessionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = VideoBackground.taskId
        getSystemService(ActivityManager::class.java)?.appTasks
            ?.firstOrNull { task -> runCatching { task.taskInfo?.let(::taskIdOf) }.getOrNull() == id }
            ?.moveToFront()
        finish()
    }

    @Suppress("DEPRECATION")
    private fun taskIdOf(info: ActivityManager.RecentTaskInfo): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.taskId else info.id
}
