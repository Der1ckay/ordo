/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.filelist

import android.content.Intent
import java.util.UUID

/**
 * A folder shortcut of a server needs the not exported launch activity, which exists from API 26 only; older
 * systems would start the exported list, which refuses a start folder that is not local.
 */
internal fun folderShortcutAvailable(isLocal: Boolean, isDirectory: Boolean, sdkInt: Int): Boolean =
    isLocal || !isDirectory || sdkInt >= 26

/**
 * Tells the intents Ordo starts its own file list with from those of other apps (FileListActivity is exported).
 * An own start carries a one-time nonce made in this process; [admit] consumes it when the activity starts and the
 * result goes into the fragment's arguments (`FileListFragment.Args.isOwnStart`), which the system keeps across a
 * process death and which no other app can write. Nothing that leaves the process holds a stamp: the launcher
 * shortcut points at the not exported [FileListLaunchActivity] (API 26+) or carries none (older).
 * `callingPackage` cannot tell: FLAG_ACTIVITY_FORWARD_RESULT lets another app pass on a result as if Ordo asked.
 */
internal object FileListOrigin {
    const val EXTRA = "me.zhanghai.android.files.extra.OWN_START"

    private const val MAX_PENDING = 64

    private val pending = LinkedHashSet<String>()

    fun stamp(intent: Intent): Intent = intent.putExtra(EXTRA, newNonce())

    internal fun newNonce(): String = UUID.randomUUID().toString().also {
        synchronized(pending) {
            pending.add(it)
            // Nonces of intents that never started stay few: drop the oldest.
            while (pending.size > MAX_PENDING) {
                pending.remove(pending.first())
            }
        }
    }

    /** True once for a nonce [newNonce] made; a forged, repeated or missing value is false. */
    internal fun consume(nonce: String?): Boolean =
        nonce != null && synchronized(pending) { pending.remove(nonce) }

    /** The intent for the fragment, without the stamp, and whether the stamp was a valid nonce. */
    fun admit(intent: Intent): Pair<Intent, Boolean> {
        val own = consume(intent.getStringExtra(EXTRA))
        return Intent(intent).apply { removeExtra(EXTRA) } to own
    }
}
