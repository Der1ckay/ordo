/*
 * Copyright (c) 2019 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ftpserver

import android.os.Bundle
import android.view.View
import me.zhanghai.android.files.R
import me.zhanghai.android.files.settings.highlightPreference
import me.zhanghai.android.files.settings.tintIcons
import me.zhanghai.android.files.ui.PreferenceFragmentCompat

class FtpServerPreferenceFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferencesFix(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.ftp_server)
        preferenceScreen.tintIcons()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Only on the way in from a hit of the settings search, not again after a rotation.
        if (savedInstanceState == null) {
            requireActivity().intent.getStringExtra(FtpServerActivity.EXTRA_HIGHLIGHT)?.let { highlightPreference(it) }
        }
    }
}
