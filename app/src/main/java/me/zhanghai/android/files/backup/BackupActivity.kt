/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.backup

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.fragment.app.add
import androidx.fragment.app.commit
import me.zhanghai.android.files.BuildConfig
import me.zhanghai.android.files.app.AppActivity

class BackupActivity : AppActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // A password shown in clear must not end up in screenshots or the recent apps overview, as in the vault.
        if (!BuildConfig.DEBUG) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        // Calls ensureSubDecor().
        findViewById<View>(android.R.id.content)
        if (savedInstanceState == null) {
            supportFragmentManager.commit { add<BackupFragment>(android.R.id.content) }
        }
    }
}
