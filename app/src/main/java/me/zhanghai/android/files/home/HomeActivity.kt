/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.commit
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import kotlinx.coroutines.launch
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.filelist.FileListActivity
import me.zhanghai.android.files.settings.Settings
import me.zhanghai.android.files.util.valueCompat

class HomeActivity : AppActivity() {
    private var waitingForOnboarding = false
    private val onboarding = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        waitingForOnboarding = false
        showHome()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Settings.SHOW_HOME_ON_START.valueCompat &&
            !intent.getBooleanExtra(EXTRA_FORCE_HOME, false)
        ) {
            startActivity(Intent(this, FileListActivity::class.java))
            finish()
            return
        }
        waitingForOnboarding = savedInstanceState?.getBoolean(STATE_ONBOARDING) == true
        if (!waitingForOnboarding && supportFragmentManager.findFragmentById(android.R.id.content) == null) {
            lifecycleScope.launch {
                val done = OnboardingActivity.isDone(applicationContext)
                lifecycle.withStarted {
                    if (done) {
                        showHome()
                    } else {
                        waitingForOnboarding = true
                        onboarding.launch(Intent(this@HomeActivity, OnboardingActivity::class.java))
                    }
                }
            }
        }
    }

    private fun showHome() {
        if (supportFragmentManager.findFragmentById(android.R.id.content) == null) {
            supportFragmentManager.commit { add(android.R.id.content, HomeFragment()) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_ONBOARDING, waitingForOnboarding)
    }

    companion object {
        const val EXTRA_FORCE_HOME = "me.zhanghai.android.files.extra.FORCE_HOME"
        private const val STATE_ONBOARDING = "onboarding"
    }
}
