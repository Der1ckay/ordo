/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.gallery

import me.zhanghai.android.files.home.MediaFoldersActivity

/**
 * The gallery as its own app on the home screen ("Ordo Bilder"): the launcher aliases point here, and the manifest
 * gives it its own task, name and icon, so it behaves like a separate app while sharing everything with Ordo.
 */
class ImagesLauncherActivity : MediaFoldersActivity()
