/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * Where every audiobook and podcast file stopped, so a book goes on there after other playback, a restart and a
 * reboot. Songs are never kept. The key is the media id of the queue persistence ([PlaybackStateStore]); only Ordo's
 * own preferences, never sent anywhere and, like the queue state, not part of any backup. The newest [MAX_ENTRIES]
 * files stay; a file heard to the end stays too, stored as finished, and leaves only through the cap, a missing file
 * or "From the beginning".
 */
class LongFormPositionStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private var entriesCache: List<Entry>? = null

    @Synchronized
    fun read(): List<Entry> = entriesCache
        ?: decode(preferences.getString(KEY_POSITIONS, null)).also { entriesCache = it }

    /** The stored position of [pathUri]; one whose file is gone ([exists]) is dropped on the way. */
    @Synchronized
    fun find(pathUri: String, exists: (String) -> Boolean): Entry? {
        val entry = read().find { it.pathUri == pathUri } ?: return null
        if (exists(pathUri)) return entry
        forget(pathUri)
        return null
    }

    @Synchronized
    fun save(pathUri: String, positionMs: Long, durationMs: Long, nowMs: Long) {
        val updated = update(read(), pathUri, positionMs, durationMs, nowMs)
        if (updated == read()) return
        entriesCache = updated
        preferences.edit { putString(KEY_POSITIONS, encode(updated)) }
    }

    @Synchronized
    fun forget(pathUri: String) {
        val entries = read()
        if (entries.none { it.pathUri == pathUri }) return
        val updated = entries.filter { it.pathUri != pathUri }
        entriesCache = updated
        preferences.edit { putString(KEY_POSITIONS, encode(updated)) }
    }

    data class Entry(val pathUri: String, val positionMs: Long, val durationMs: Long, val savedMs: Long)

    companion object {
        private const val PREFERENCES_NAME = "audio_long_form_positions"
        private const val KEY_POSITIONS = "positions"
        internal const val MAX_ENTRIES = 300
        internal const val LONG_FORM_MIN_MS = 20 * 60_000L
        /** A stored position is only worth continuing at when it is further in than this. */
        internal const val RESUME_MIN_MS = 10_000L
        private const val FINISHED_TAIL_MS = 15_000L
        private const val FINISHED_FRACTION = 0.98
        /** How far into a track a start may be and still count as "from the beginning" when the queue moves on. */
        internal const val FROM_START_SLACK_MS = 1_000L

        /** An audiobook or podcast as Android marks it ([markedByAndroid]), or any track of 20 minutes or more. */
        internal fun isLongForm(markedByAndroid: Boolean, durationMs: Long): Boolean =
            markedByAndroid || durationMs >= LONG_FORM_MIN_MS

        /** Heard to the end: in the last 15 seconds or at 98 % and more. */
        internal fun isFinished(positionMs: Long, durationMs: Long): Boolean =
            durationMs > 0 && (durationMs - positionMs <= FINISHED_TAIL_MS || positionMs >= durationMs * FINISHED_FRACTION)

        /**
         * [entries] after [pathUri] stopped at [positionMs]: moved to the front, the oldest beyond [maxEntries] gone.
         * Every file stays, one heard to the end ([isFinished]) as finished; whether it resumes is [resumeStart].
         */
        internal fun update(
            entries: List<Entry>,
            pathUri: String,
            positionMs: Long,
            durationMs: Long,
            nowMs: Long,
            maxEntries: Int = MAX_ENTRIES
        ): List<Entry> {
            val existingDurationMs = entries.find { it.pathUri == pathUri }?.durationMs ?: 0L
            val others = entries.filter { it.pathUri != pathUri }
            val knownDurationMs = durationMs.takeIf { it > 0L } ?: existingDurationMs
            return (listOf(Entry(pathUri, positionMs, knownDurationMs, nowMs)) + others)
                .sortedByDescending { it.savedMs }.take(maxEntries)
        }

        /** Whether a discontinuity left the old item, including replacement at the same queue index. */
        internal fun leftMediaItem(oldMediaId: String, newMediaId: String?, oldIndex: Int, newIndex: Int): Boolean =
            oldMediaId != newMediaId || oldIndex != newIndex

        /**
         * Where a track started from its beginning goes on: the stored position, or null to play from [startMs].
         * A start that already asks for a position (a restored queue, a seek) is left alone.
         */
        internal fun resumeStart(entry: Entry?, startMs: Long, slackMs: Long = 0L): Long? =
            entry?.positionMs?.takeIf {
                startMs <= slackMs && it > RESUME_MIN_MS && !isFinished(it, entry.durationMs)
            }

        /** More than half of the files ([marked] by Android, duration in ms) are long-form: a book, not an album. */
        internal fun isMostlyLongForm(files: List<Pair<Boolean, Long>>): Boolean =
            files.count { isLongForm(it.first, it.second) } * 2 > files.size

        /**
         * Where "Play" on a whole book starts: the file of [paths] (shown order) saved last in [entries] (by path), or
         * the file after it when that one was finished, or the first file when it was the last one or none is saved.
         */
        internal fun bookStartIndex(paths: List<String>, entries: Map<String, Entry>): Int {
            val last = paths.mapIndexedNotNull { index, path -> entries[path]?.let { index to it } }
                .maxByOrNull { it.second.savedMs } ?: return 0
            if (!isFinished(last.second.positionMs, last.second.durationMs)) return last.first
            return if (last.first + 1 < paths.size) last.first + 1 else 0
        }

        /** "1:23:45", or "5:02" below an hour. */
        internal fun clock(milliseconds: Long): String {
            val totalSeconds = milliseconds.coerceAtLeast(0L) / 1_000L
            val hours = totalSeconds / 3_600L
            return if (hours > 0) "%d:%02d:%02d".format(hours, totalSeconds % 3_600L / 60L, totalSeconds % 60L)
            else "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
        }

        /** Whether a notice for [resumedMediaId] is current, new and still fresh enough to show at [nowMs]. */
        internal fun shouldAnnounce(
            resumedMediaId: String, currentMediaId: String?, resumedAtMs: Long, lastShownMs: Long, nowMs: Long,
            maxAgeMs: Long = 10_000L
        ): Boolean = resumedMediaId == currentMediaId && resumedAtMs > lastShownMs &&
            nowMs - resumedAtMs in 0..maxAgeMs

        /** Whether a pending resume is ready to publish now that its item is current. */
        internal fun shouldPublishResume(
            resumedMediaId: String?, currentMediaId: String?, resumedAtMs: Long
        ): Boolean = resumedMediaId != null && resumedMediaId == currentMediaId && resumedAtMs == 0L

        internal fun encode(entries: List<Entry>): String =
            JSONArray(entries.map {
                JSONObject().put("p", it.pathUri).put("o", it.positionMs).put("d", it.durationMs).put("t", it.savedMs)
            }).toString()

        internal fun decode(value: String?): List<Entry> {
            if (value.isNullOrBlank()) return emptyList()
            return try {
                val json = JSONArray(value)
                (0 until json.length()).mapNotNull { index ->
                    val item = json.optJSONObject(index) ?: return@mapNotNull null
                    val path = item.optString("p").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    Entry(
                        path, item.optLong("o", 0L).coerceAtLeast(0L), item.optLong("d", 0L).coerceAtLeast(0L),
                        item.optLong("t", 0L)
                    )
                }.take(MAX_ENTRIES)
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

/** Latest position waiting for MediaStore to say whether its file is an audiobook or podcast. */
internal class PendingLongFormPositions {
    data class Position(val positionMs: Long, val durationMs: Long)

    private val positions = mutableMapOf<String, Position>()

    fun put(mediaId: String, positionMs: Long, durationMs: Long) {
        positions[mediaId] = Position(positionMs, durationMs)
    }

    fun take(mediaId: String): Position? = positions.remove(mediaId)

    fun remove(mediaId: String) {
        positions.remove(mediaId)
    }
}
