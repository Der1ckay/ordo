/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.home

import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.databinding.CloudAppRowBinding
import me.zhanghai.android.files.databinding.CloudAppsSheetBinding
import me.zhanghai.android.files.util.showToast

/** Lists the cloud storage apps installed on the device; a tap opens that app. Nothing else: no network, no account. */
class CloudAppsSheet : BottomSheetDialogFragment() {
    private var _binding: CloudAppsSheetBinding? = null
    private val binding get() = checkNotNull(_binding)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = CloudAppsSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        // Open in full, as the other sheets: on a landscape phone the collapsed peek would show the title alone.
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        // Read on every return to the sheet: an app may have been installed or removed in between.
        render()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private class App(val packageName: String, val label: CharSequence, val icon: Drawable)

    private var loadJob: Job? = null

    // Asking the package manager and loading labels and icons can take a moment: off the main thread, as in the
    // app manager. Until the answer is there the sheet keeps what it showed (at first only its title), so the
    // "no cloud app" text never flashes up on a device that has one.
    private fun render() {
        val packageManager = requireContext().applicationContext.packageManager
        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                // An app counts only when it can be started: a disabled one has no launch intent.
                offeredCloudApps(
                    CLOUD_APP_PACKAGES.filterTo(mutableSetOf()) {
                        packageManager.getLaunchIntentForPackage(it) != null
                    }
                ).mapNotNull { packageName ->
                    try {
                        val info = packageManager.getApplicationInfo(packageName, 0)
                        App(packageName, info.loadLabel(packageManager), info.loadIcon(packageManager))
                    } catch (e: PackageManager.NameNotFoundException) {
                        null
                    }
                }
            }
            val binding = _binding ?: return@launch
            binding.message.setText(if (apps.isEmpty()) R.string.home_cloud_empty else R.string.home_cloud_note)
            binding.apps.removeAllViews()
            for (app in apps) {
                val row = CloudAppRowBinding.inflate(layoutInflater, binding.apps, true)
                row.icon.setImageDrawable(app.icon)
                row.name.text = app.label
                row.root.setOnClickListener { open(app.packageName) }
            }
        }
    }

    private fun open(packageName: String) {
        // Asked again at the tap: the app may have been removed or disabled while the sheet was open.
        val intent = requireContext().packageManager.getLaunchIntentForPackage(packageName)
        try {
            if (intent == null) throw ActivityNotFoundException(packageName)
            startActivity(intent)
            dismiss()
        } catch (e: ActivityNotFoundException) {
            showToast(R.string.activity_not_found)
            render()
        } catch (e: SecurityException) {
            showToast(R.string.activity_not_found)
            render()
        }
    }

    companion object {
        const val TAG = "CloudAppsSheet"
    }
}
